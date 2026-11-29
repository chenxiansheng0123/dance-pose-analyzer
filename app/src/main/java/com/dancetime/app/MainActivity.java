package com.dancetime.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dancetime.app.store.ActionMeta;
import com.dancetime.app.store.ActionStore;
import com.dancetime.app.ui.ActionsAdapter;
import com.dancetime.app.ui.CreateActionActivity;
import com.dancetime.app.ui.ScoreActivity;
import com.google.android.material.button.MaterialButton;

import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final int CREATE_ACTION_REQUEST = 1002;

    private ActionStore store;
    private ActionsAdapter adapter;
    private RecyclerView listView;
    private View emptyView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        store = new ActionStore(this);
        
        listView = findViewById(R.id.actions_list);
        emptyView = findViewById(R.id.empty_view);
        listView.setLayoutManager(new LinearLayoutManager(this));

        adapter = new ActionsAdapter(
                this::onActionClick,
                this::onDeleteClick
        );
        listView.setAdapter(adapter);

        MaterialButton btnCreate = findViewById(R.id.btn_create);
        btnCreate.setOnClickListener(v -> startCreateAction());

        MaterialButton btnDuo = findViewById(R.id.btn_duo);
        btnDuo.setOnClickListener(v -> {
            Intent i = new Intent(this, com.dancetime.app.ui.DuoScoreActivity.class);
            startActivity(i);
        });

        loadActions();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadActions();
    }

    // ── 数据加载 ──────────────────────────────────────────────

    private void loadActions() {
        List<ActionMeta> actions = store.listAll();
        adapter.setData(actions);
        emptyView.setVisibility(actions.isEmpty() ? View.VISIBLE : View.GONE);
        listView.setVisibility(actions.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ── 操作 ──────────────────────────────────────────────────

    private void onActionClick(ActionMeta action) {
        Intent intent = new Intent(this, ScoreActivity.class);
        intent.putExtra("action_id", action.id);
        intent.putExtra("action_name", action.name);
        startActivity(intent);
    }

    private void onDeleteClick(ActionMeta action) {
        new AlertDialog.Builder(this)
                .setTitle("删除标准动作")
                .setMessage("确定删除「" + action.name + "」？此操作无法撤销。")
                .setPositiveButton("删除", (d, w) -> {
                    if (store.delete(action.id)) {
                        Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
                        loadActions();
                    } else {
                        Toast.makeText(this, "删除失败", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void startCreateAction() {
        Intent intent = new Intent(this, CreateActionActivity.class);
        startActivityForResult(intent, CREATE_ACTION_REQUEST);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CREATE_ACTION_REQUEST && resultCode == RESULT_OK) {
            loadActions();
        }
    }
}
