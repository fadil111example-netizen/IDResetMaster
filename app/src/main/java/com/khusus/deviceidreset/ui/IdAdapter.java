package com.khusus.deviceidreset.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.khusus.deviceidreset.R;
import com.khusus.deviceidreset.model.IdItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders each device identifier with its current value and the freshly
 * generated replacement, colour-coded by status.
 */
public class IdAdapter extends RecyclerView.Adapter<IdAdapter.Holder> {

    private final List<IdItem> items = new ArrayList<>();

    public void submit(List<IdItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    public void update(IdItem item) {
        int idx = items.indexOf(item);
        if (idx >= 0) {
            notifyItemChanged(idx);
        }
    }

    public List<IdItem> items() {
        return items;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_id, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        IdItem item = items.get(position);
        h.title.setText(label(item.kind));
        h.current.setText(item.current == null || item.current.isEmpty()
                ? h.itemView.getContext().getString(R.string.value_unknown)
                : item.current);

        boolean hasNew = item.replacement != null && !item.replacement.isEmpty();
        h.newValue.setText(hasNew ? item.replacement
                : h.itemView.getContext().getString(R.string.value_unknown));

        int statusColor = statusColor(h, item);
        h.status.setText(statusLabel(h, item));
        h.status.setTextColor(statusColor);
        h.dot.setBackgroundResource(statusDot(item));
        h.newValue.setTextColor(statusColor);
    }

    private int statusColor(Holder h, IdItem item) {
        Context ctx = h.itemView.getContext();
        switch (item.status) {
            case SUCCESS:
                return ContextCompat.getColor(ctx, R.color.neon_green);
            case FAILED:
                return ContextCompat.getColor(ctx, R.color.neon_red);
            case WORKING:
                return ContextCompat.getColor(ctx, R.color.neon_amber);
            default:
                return ContextCompat.getColor(ctx, R.color.text_muted);
        }
    }

    private int statusDot(IdItem item) {
        switch (item.status) {
            case SUCCESS:
                return R.drawable.dot_green;
            case FAILED:
                return R.drawable.dot_red;
            case WORKING:
                return R.drawable.dot_amber;
            default:
                return R.drawable.dot_amber;
        }
    }

    private String statusLabel(Holder h, IdItem item) {
        String note = item.note == null ? "" : item.note;
        switch (item.status) {
            case SUCCESS:
                return note.isEmpty() ? "OK" : "OK \u2022 " + note;
            case FAILED:
                return note.isEmpty() ? "GAGAL" : "GAGAL \u2022 " + note;
            case WORKING:
                return "MENULIS\u2026";
            default:
                return note.isEmpty() ? "SIAP" : note;
        }
    }

    private String label(IdItem.Kind kind) {
        switch (kind) {
            case ANDROID_ID:
                return "Android ID";
            case SERIAL:
                return "Serial Number";
            case BUILD_SERIAL:
                return "Boot Serial";
            case BUILD_FINGERPRINT:
                return "Build Fingerprint";
            case GSF_ID:
                return "GSF ID";
            case IMEI:
                return "IMEI";
            case WIFI_MAC:
                return "MAC Wi-Fi";
            case BT_MAC:
                return "MAC Bluetooth";
            case BOOT_ID:
                return "Boot ID";
            default:
                return kind.name();
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView current;
        final TextView newValue;
        final TextView status;
        final View dot;

        Holder(@NonNull View v) {
            super(v);
            title = v.findViewById(R.id.itemTitle);
            current = v.findViewById(R.id.itemCurrent);
            newValue = v.findViewById(R.id.itemNew);
            status = v.findViewById(R.id.itemStatus);
            dot = v.findViewById(R.id.itemDot);
        }
    }
}
