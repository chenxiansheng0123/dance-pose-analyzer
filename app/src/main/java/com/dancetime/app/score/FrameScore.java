package com.dancetime.app.score;

import java.util.Map;

public class FrameScore {
    public final float score;
    public final Map<String, Float> jointErrors;
    public final Map<String, Float> jointScores;

    public FrameScore(float score, Map<String, Float> jointErrors,
                      Map<String, Float> jointScores) {
        this.score = score;
        this.jointErrors = jointErrors;
        this.jointScores = jointScores;
    }
}
