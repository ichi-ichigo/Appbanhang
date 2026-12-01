package com.example.appbanhang.smartcard.service;

import android.content.Context;
import com.example.appbanhang.SmarteshopApp;
import com.example.appbanhang.firebase.FirebaseHelper;
import com.example.appbanhang.smartcard.model.CardProfile;
import com.example.appbanhang.smartcard.model.CardTransaction;
import com.example.appbanhang.smartcard.model.PinVerificationResult;
import com.example.appbanhang.smartcard.model.VirtualCard;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import java.util.List;
import java.util.Map;

/** Android facade for the Java Card applet. Card state and secret operations live in the simulator. */
public final class VirtualCardManager {
    private static VirtualCardManager instance;
    private final AppletCardManager applet;

    public interface CardCallback {
        void onSuccess(VirtualCard card);
        void onNotFound();
        void onError(String message);
    }
    public interface VerifyCallback {
        void onResult(PinVerificationResult result);
        void onError(String message);
    }
    public interface ProfileCallback {
        void onSuccess(CardProfile profile);
        void onError(String message);
    }
    public interface TransactionCallback {
        void onSuccess(CardTransaction transaction, VirtualCard card);
        void onError(String message);
    }
    public interface TransactionListCallback {
        void onSuccess(List<CardTransaction> transactions);
        void onError(String message);
    }
    public interface CardListCallback {
        void onSuccess(List<VirtualCard> cards);
        void onError(String message);
    }
    public interface SimpleCallback {
        void onSuccess();
        void onError(String message);
    }

    private VirtualCardManager() {
        this(SmarteshopApp.getInstance(), FirebaseHelper.getFirestore(), FirebaseHelper.getAuth(),
                new JavaCardBridgeClient(SmarteshopApp.getInstance(), FirebaseHelper.getAuth()));
    }
    VirtualCardManager(Context context, FirebaseFirestore db, FirebaseAuth auth, JavaCardBridgeClient bridge) {
        applet = new AppletCardManager(context, db, auth, bridge);
    }
    public static synchronized VirtualCardManager getInstance() {
        if (instance == null) instance = new VirtualCardManager();
        return instance;
    }

    public void getCardForCurrentUser(CardCallback callback) { applet.getCurrent(callback); }
    public void getCardById(String payload, CardCallback callback) { applet.getById(payload, callback); }
    public void issueCard(String name, String pin, CardCallback callback) { applet.issue(name, pin, callback); }
    public void issueCard(Context context, String name, String pin, CardCallback callback) { issueCard(name, pin, callback); }
    public void verifyPinAndSync(VirtualCard card, String pin, VerifyCallback callback) { applet.verify(card, pin, null, callback); }
    public void changePinAndSync(VirtualCard card, String oldPin, String newPin, VerifyCallback callback) { applet.verify(card, oldPin, newPin, callback); }
    public void loadProfile(VirtualCard card, String pin, ProfileCallback callback) { applet.profile(card, pin, null, callback); }
    public void saveProfile(VirtualCard card, String pin, CardProfile profile, ProfileCallback callback) { applet.profile(card, pin, profile, callback); }
    public void topUpBalance(VirtualCard card, String pin, long amount, TransactionCallback callback) { applet.wallet(card, pin, amount, "", null, callback); }
    public void topUpBalance(Context context, VirtualCard card, String pin, long amount, TransactionCallback callback) { topUpBalance(card, pin, amount, callback); }
    public void payOrder(VirtualCard card, String pin, String orderId, Map<String, Object> order, TransactionCallback callback) {
        final long amount;
        try { amount = CardCheckout.amount(order); }
        catch (RuntimeException invalid) { callback.onError("Tổng tiền thanh toán thẻ không hợp lệ."); return; }
        applet.wallet(card, pin, amount, orderId, order, callback);
    }
    public void getTransactions(String cardId, TransactionListCallback callback) { applet.history(cardId, callback); }
    public void getAllCards(CardListCallback callback) { applet.allCards(callback); }
    public void unlockCard(String cardId, SimpleCallback callback) { applet.status(cardId, VirtualCard.STATUS_ACTIVE, callback); }
    public void lockCard(String cardId, SimpleCallback callback) { applet.status(cardId, VirtualCard.STATUS_BLOCKED, callback); }
    public void authenticateApplet(VirtualCard card, String pin, SimpleCallback callback) { applet.challenge(card, pin, callback); }
    public void sendAppletDemo(VirtualCard card, String command, String pin, String session, JavaCardBridgeClient.Callback callback) { applet.demo(card, command, pin, session, callback); }
}
