package com.dancetime.app.store;

import android.content.Context;
import android.util.Log;

import com.dancetime.app.pose.JointAngle;
import com.dancetime.app.pose.PoseFrame;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * 标准动作的本地存储。
 *
 * 结构：
 *   内部存储 / actions /
 *       <action_id>.json        ← 包含元数据 + 帧数据
 *       <action_id>_thumb.jpg   ← 缩略图（可选）
 *
 * 用内部存储（getFilesDir）不需要任何存储权限，
 * 且只有本 APP 能访问，数据随卸载自动删除。
 */
public class ActionStore {

    private static final String TAG = "ActionStore";
    private static final String DIR = "actions";

    private final File actionsDir;
    private final Gson gson;

    public ActionStore(Context context) {
        actionsDir = new File(context.getFilesDir(), DIR);
        actionsDir.mkdirs();
        gson = new GsonBuilder().create();
    }

    // ── 保存 ──────────────────────────────────────────────────

    public void save(ActionMeta meta, List<PoseFrame> frames) throws Exception {
        ActionData data = new ActionData(meta, frames);
        File f = actionFile(meta.id);
        try (FileWriter w = new FileWriter(f)) {
            gson.toJson(data, w);
        }
        Log.d(TAG, "Saved action: " + meta.id + " (" + frames.size() + " frames)");
    }

    // ── 加载 ──────────────────────────────────────────────────

    public List<ActionMeta> listAll() {
        List<ActionMeta> result = new ArrayList<>();
        File[] files = actionsDir.listFiles(
                f -> f.getName().endsWith(".json"));
        if (files == null) return result;
        for (File f : files) {
            try (FileReader r = new FileReader(f)) {
                ActionData data = gson.fromJson(r, ActionData.class);
                if (data != null && data.meta != null) result.add(data.meta);
            } catch (Exception e) {
                Log.w(TAG, "Failed to load " + f.getName() + ": " + e.getMessage());
            }
        }
        result.sort((a, b) -> Long.compare(b.createdAt, a.createdAt));
        return result;
    }

    public List<PoseFrame> loadFrames(String actionId) throws Exception {
        File f = actionFile(actionId);
        if (!f.exists()) throw new Exception("动作不存在: " + actionId);
        try (FileReader r = new FileReader(f)) {
            ActionData data = gson.fromJson(r, ActionData.class);
            if (data == null || data.frames == null) throw new Exception("文件损坏");
            return rebuildFrames(data.frames);
        }
    }

    // ── 删除 ──────────────────────────────────────────────────

    public boolean delete(String actionId) {
        return actionFile(actionId).delete();
    }

    // ── 工具 ──────────────────────────────────────────────────

    private File actionFile(String id) {
        // id 中不允许出现路径分隔符，防止目录穿越
        String safeId = id.replaceAll("[^\\w\\u4e00-\\u9fa5\\-]", "_");
        return new File(actionsDir, safeId + ".json");
    }

    /**
     * Gson 反序列化后 PoseFrame 里的字段是 LinkedTreeMap，
     * 需要手动重建成强类型对象。
     */
    private List<PoseFrame> rebuildFrames(List<RawFrame> raw) {
        List<PoseFrame> out = new ArrayList<>();
        for (RawFrame rf : raw) {
            List<JointAngle> joints = new ArrayList<>();
            if (rf.joints != null) {
                for (RawJoint rj : rf.joints) {
                    joints.add(new JointAngle(rj.name, rj.angleDeg, rj.visibility));
                }
            }
            out.add(new PoseFrame(rf.timestampMs, joints));
        }
        return out;
    }

    // ── 数据结构（用于 Gson 序列化） ─────────────────────────

    static class ActionData {
        ActionMeta meta;
        List<RawFrame> frames;

        ActionData(ActionMeta meta, List<PoseFrame> poseFrames) {
            this.meta = meta;
            this.frames = new ArrayList<>();
            for (PoseFrame pf : poseFrames) {
                RawFrame rf = new RawFrame();
                rf.timestampMs = pf.timestampMs;
                rf.joints = new ArrayList<>();
                for (JointAngle ja : pf.joints) {
                    RawJoint rj = new RawJoint();
                    rj.name = ja.name;
                    rj.angleDeg = ja.angleDeg;
                    rj.visibility = ja.visibility;
                    rf.joints.add(rj);
                }
                this.frames.add(rf);
            }
        }
    }

    static class RawFrame {
        long timestampMs;
        List<RawJoint> joints;
    }

    static class RawJoint {
        String name;
        float angleDeg;
        float visibility;
    }
}
