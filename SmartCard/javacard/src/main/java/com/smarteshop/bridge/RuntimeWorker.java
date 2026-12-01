package com.smarteshop.bridge;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.smartcardio.Card;
import javax.smartcardio.CardException;
import javax.smartcardio.CardTerminal;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;
import javax.smartcardio.TerminalFactory;

/** JSON stdio transport to the CAP applet running in JCIDE's native VM. */
public final class RuntimeWorker {
    private static final Gson GSON = new Gson();
    private static final String DEFAULT_READER = "JAVACOS Virtual Contact Reader 0";
    private static final Set<String> CARD_ACTIONS = Set.of("create", "connect", "exchange", "reset");
    private final String readerName;
    private final Path lockFile;
    private Card card;
    private String connectedCardId;
    private FileChannel leaseChannel;
    private FileLock lease;

    private RuntimeWorker(String engine, String readerName, String lockFilename) {
        if (!Set.of("pcsc", "jcide").contains(engine.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("JCIDE_RUNTIME_REQUIRED");
        }
        this.readerName = readerName.isBlank() ? DEFAULT_READER : readerName;
        lockFile = lockFilename.isBlank() ? null : Path.of(lockFilename).normalize();
        if (lockFile != null && !lockFile.isAbsolute()) throw new IllegalArgumentException("INVALID_LOCK_PATH");
    }

    private JsonObject execute(JsonObject request) throws CardException {
        String action = requiredString(request, "action");
        JsonObject response = new JsonObject();
        response.addProperty("engine", "JCIDE_PCSC");
        if (action.equals("health")) {
            List<CardTerminal> terminals = readers();
            response.add("readers", GSON.toJsonTree(terminals.stream().map(CardTerminal::getName).toList()));
            CardTerminal configured = terminals.stream().filter(terminal -> terminal.getName().equals(readerName))
                    .findFirst().orElse(null);
            response.addProperty("readerName", readerName);
            response.addProperty("cardPresent", configured != null && configured.isCardPresent());
        } else if (action.equals("acquire")) {
            acquire();
        } else if (action.equals("release")) {
            release();
        } else if (action.equals("disconnect")) {
            disconnect();
        } else {
            if (!CARD_ACTIONS.contains(action)) throw new IllegalArgumentException("INVALID_RUNTIME_ACTION");
            String cardId = requiredString(request, "cardId");
            if (!cardId.matches("CARD-[A-F0-9]{24}")) {
                throw new IllegalArgumentException("INVALID_CARD_IDENTITY");
            }
            CommandAPDU command = action.equals("exchange") ? command(request) : null;
            connect(cardId);
            if (action.equals("exchange")) {
                ResponseAPDU result = exchange(command);
                response.addProperty("response", Base64.getEncoder().encodeToString(result.getBytes()));
            } else if (action.equals("reset")) {
                reset();
            }
            // Provisioning/restoration belongs to the native controller. Creating or
            // connecting a transport never fabricates an applet or EEPROM image here.
        }
        response.addProperty("ok", true);
        return response;
    }

    private static String requiredString(JsonObject request, String name) {
        JsonElement value = request.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("INVALID_RUNTIME_REQUEST");
        }
        return value.getAsString();
    }

    private static CommandAPDU command(JsonObject request) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(requiredString(request, "apdu"));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("INVALID_APDU");
        }
        if (bytes.length < 4 || bytes.length > 261) throw new IllegalArgumentException("INVALID_APDU");
        try {
            return new CommandAPDU(bytes);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("INVALID_APDU");
        }
    }

    private static List<CardTerminal> readers() throws CardException {
        return TerminalFactory.getDefault().terminals().list();
    }

    private void acquire() {
        if (lease != null && lease.isValid()) return;
        if (lockFile == null) throw new IllegalStateException("NATIVE_LOCK_NOT_CONFIGURED");
        FileChannel candidate = null;
        try {
            candidate = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock acquired = candidate.lock();
            leaseChannel = candidate;
            lease = acquired;
        } catch (IOException | IllegalStateException exception) {
            if (candidate != null) {
                try { candidate.close(); } catch (IOException ignored) { }
            }
            throw new IllegalStateException("NATIVE_LOCK_UNAVAILABLE");
        }
    }

    private void release() {
        FileLock previousLease = lease;
        FileChannel previousChannel = leaseChannel;
        lease = null;
        leaseChannel = null;
        IOException failure = null;
        try {
            if (previousLease != null && previousLease.isValid()) previousLease.release();
        } catch (IOException exception) {
            failure = exception;
        } finally {
            if (previousChannel != null) {
                try { previousChannel.close(); }
                catch (IOException exception) { if (failure == null) failure = exception; }
            }
        }
        if (failure != null) throw new IllegalStateException("NATIVE_LOCK_RELEASE_FAILED");
    }

    private void connect(String cardId) throws CardException {
        if (card != null && !cardId.equals(connectedCardId)) disconnect();
        if (card != null) return;
        CardTerminal terminal = readers().stream().filter(reader -> reader.getName().equals(readerName))
                .findFirst().orElseThrow(() -> new IllegalStateException("JCIDE_READER_UNAVAILABLE"));
        if (!terminal.isCardPresent()) throw new IllegalStateException("JCIDE_CARD_UNAVAILABLE");
        card = terminal.connect("*");
        connectedCardId = cardId;
    }

    private ResponseAPDU exchange(CommandAPDU command) {
        Card target = card;
        boolean exclusive = false;
        Exception failure = null;
        ResponseAPDU result = null;
        try {
            target.beginExclusive();
            exclusive = true;
            result = target.getBasicChannel().transmit(command);
        } catch (CardException | IllegalStateException exception) {
            failure = exception;
        } finally {
            if (exclusive) {
                try {
                    target.endExclusive();
                } catch (CardException | IllegalStateException exception) {
                    if (failure == null) failure = exception;
                }
            }
        }
        if (failure != null) {
            disconnect();
            // A transport/transaction failure can happen after card execution. The
            // controller must reconcile the outcome; this worker never replays it.
            throw new IllegalStateException("CARD_OUTCOME_UNKNOWN");
        }
        return result;
    }

    private void reset() {
        Card previous = card;
        card = null;
        connectedCardId = null;
        try {
            previous.disconnect(true);
        } catch (CardException | IllegalStateException exception) {
            throw new IllegalStateException("CARD_OUTCOME_UNKNOWN");
        }
    }

    private void disconnect() {
        Card previous = card;
        card = null;
        connectedCardId = null;
        if (previous == null) return;
        try {
            previous.disconnect(false);
        } catch (CardException | IllegalStateException ignored) {
            // Cleanup does not retry an APDU or change card contents.
        }
    }

    public static void main(String[] args) throws Exception {
        String engine = "pcsc";
        String reader = DEFAULT_READER;
        String lockFilename = "";
        for (String argument : args) {
            if (argument.startsWith("--engine=")) engine = argument.substring(9);
            else if (argument.startsWith("--reader=")) reader = argument.substring(9);
            else if (argument.startsWith("--lock-file=")) lockFilename = argument.substring(12);
            else throw new IllegalArgumentException("INVALID_RUNTIME_OPTION");
        }
        RuntimeWorker worker = new RuntimeWorker(engine, reader, lockFilename);
        BufferedReader input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintWriter output = new PrintWriter(new OutputStreamWriter(System.out, StandardCharsets.UTF_8), true);
        // Keep provider diagnostics out of the protocol and never retain APDU/PIN logs.
        System.setOut(new PrintStream(OutputStream.nullOutputStream(), false, StandardCharsets.UTF_8));
        try {
            for (String line; (line = input.readLine()) != null;) {
                JsonObject response;
                try {
                    if (line.length() > 4096) throw new IllegalArgumentException("RUNTIME_MESSAGE_TOO_LARGE");
                    response = worker.execute(JsonParser.parseString(line).getAsJsonObject());
                } catch (Exception exception) {
                    response = new JsonObject();
                    response.addProperty("engine", "JCIDE_PCSC");
                    response.addProperty("ok", false);
                    String message = exception.getMessage();
                    response.addProperty("error", message != null && message.matches("[A-Z_]{3,80}")
                            ? message : "CARD_RUNTIME_ERROR");
                }
                output.println(GSON.toJson(response));
            }
        } finally {
            worker.disconnect();
            try { worker.release(); } catch (IllegalStateException ignored) { }
        }
    }
}
