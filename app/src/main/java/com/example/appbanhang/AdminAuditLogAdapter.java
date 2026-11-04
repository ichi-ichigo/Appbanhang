package com.example.appbanhang;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AdminAuditLogAdapter extends RecyclerView.Adapter<AdminAuditLogAdapter.AuditLogViewHolder> {

    private final List<DocumentSnapshot> docs;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", new Locale("vi", "VN"));

    public AdminAuditLogAdapter(List<DocumentSnapshot> docs) {
        this.docs = docs;
    }

    @NonNull
    @Override
    public AuditLogViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_admin_audit_log, parent, false);
        return new AuditLogViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull AuditLogViewHolder holder, int position) {
        DocumentSnapshot doc = docs.get(position);
        holder.bind(doc);
    }

    @Override
    public int getItemCount() {
        return docs.size();
    }

    class AuditLogViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvAction;
        private final TextView tvDate;
        private final TextView tvActor;
        private final TextView tvTarget;
        private final TextView tvDetails;

        AuditLogViewHolder(View itemView) {
            super(itemView);
            tvAction = itemView.findViewById(R.id.tv_audit_log_action);
            tvDate = itemView.findViewById(R.id.tv_audit_log_date);
            tvActor = itemView.findViewById(R.id.tv_audit_log_actor);
            tvTarget = itemView.findViewById(R.id.tv_audit_log_target);
            tvDetails = itemView.findViewById(R.id.tv_audit_log_details);
        }

        void bind(DocumentSnapshot doc) {
            Map<String, Object> data = doc.getData();
            if (data == null) return;

            String action = doc.getString("action");
            tvAction.setText(action != null ? action : "UNKNOWN_ACTION");

            Object createdAt = doc.get("createdAt");
            if (createdAt instanceof Timestamp) {
                Date date = ((Timestamp) createdAt).toDate();
                tvDate.setText(dateFormat.format(date));
            } else {
                tvDate.setText("—");
            }

            String actorUid = doc.getString("actorUid");
            tvActor.setText(actorUid != null ? actorUid : "system");
            
            String targetId = doc.getString("targetId");
            if (targetId == null) {
                targetId = doc.getString("targetUid"); // For role changes
            }
            tvTarget.setText(targetId != null ? targetId : "—");

            // Format all other fields as JSON-like string for details
            StringBuilder detailsStr = new StringBuilder();
            for (Map.Entry<String, Object> entry : data.entrySet()) {
                String key = entry.getKey();
                if (!key.equals("action") && !key.equals("createdAt") && !key.equals("actorUid") 
                        && !key.equals("targetId") && !key.equals("targetUid")) {
                    detailsStr.append(key).append(": ").append(entry.getValue()).append("\n");
                }
            }
            
            if (detailsStr.length() > 0) {
                tvDetails.setText(detailsStr.toString().trim());
                tvDetails.setVisibility(View.VISIBLE);
            } else {
                tvDetails.setVisibility(View.GONE);
            }
        }
    }
}
