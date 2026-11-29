package com.dancetime.app.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.dancetime.app.R;
import com.dancetime.app.store.ActionMeta;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class ActionsAdapter extends RecyclerView.Adapter<ActionsAdapter.VH> {

    private List<ActionMeta> data = new ArrayList<>();
    private final Consumer<ActionMeta> onItemClick;
    private final Consumer<ActionMeta> onDeleteClick;

    public ActionsAdapter(Consumer<ActionMeta> onItemClick,
                          Consumer<ActionMeta> onDeleteClick) {
        this.onItemClick = onItemClick;
        this.onDeleteClick = onDeleteClick;
    }

    public void setData(List<ActionMeta> newData) {
        data = newData;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_action, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        ActionMeta a = data.get(position);
        h.name.setText(a.name);
        h.summary.setText(a.summary());
        h.card.setOnClickListener(v -> onItemClick.accept(a));
        h.btnScore.setOnClickListener(v -> onItemClick.accept(a));
        h.btnDelete.setOnClickListener(v -> onDeleteClick.accept(a));
    }

    @Override
    public int getItemCount() { return data.size(); }

    static class VH extends RecyclerView.ViewHolder {
        View card;
        TextView name, summary;
        MaterialButton btnScore;
        ImageView btnDelete;

        VH(View v) {
            super(v);
            card = v;
            name = v.findViewById(R.id.action_name);
            summary = v.findViewById(R.id.action_summary);
            btnScore = v.findViewById(R.id.btn_score);
            btnDelete = v.findViewById(R.id.btn_delete);
        }
    }
}
