package com.dancetime.app.ui;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 主题管理器：负责保存和读取用户的主题偏好（深色/浅色）。
 *
 * 两套主题的设计：
 *   - 深色：霓虹运动风（深蓝黑底、荧光青色强调、适合夜间练舞）
 *   - 浅色：清爽卡片风（浅灰白底、柔和阴影、适合白天浏览）
 *
 * 切换开关放在报告页右上角 Toolbar 的 menu 里。
 */
public class ThemeManager {
    private static final String PREFS_NAME = "theme_prefs";
    private static final String KEY_IS_DARK = "is_dark_theme";

    public static boolean isDarkTheme(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_IS_DARK, true);  // 默认深色
    }

    public static void setDarkTheme(Context context, boolean isDark) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_IS_DARK, isDark).apply();
    }

    public static void toggleTheme(Context context) {
        boolean current = isDarkTheme(context);
        setDarkTheme(context, !current);
    }

    /**
     * 根据当前主题返回对应的背景色资源 ID。
     * 用于动态设置 View 的背景色。
     */
    public static int getBgPrimary(Context context) {
        return isDarkTheme(context) 
                ? com.dancetime.app.R.color.dark_bg_primary 
                : com.dancetime.app.R.color.light_bg_primary;
    }

    public static int getBgSecondary(Context context) {
        return isDarkTheme(context) 
                ? com.dancetime.app.R.color.dark_bg_secondary 
                : com.dancetime.app.R.color.light_bg_secondary;
    }

    public static int getTextPrimary(Context context) {
        return isDarkTheme(context) 
                ? com.dancetime.app.R.color.dark_text_primary 
                : com.dancetime.app.R.color.light_text_primary;
    }

    public static int getTextSecondary(Context context) {
        return isDarkTheme(context) 
                ? com.dancetime.app.R.color.dark_text_secondary 
                : com.dancetime.app.R.color.light_text_secondary;
    }

    public static int getTextTertiary(Context context) {
        return isDarkTheme(context) 
                ? com.dancetime.app.R.color.dark_text_tertiary 
                : com.dancetime.app.R.color.light_text_tertiary;
    }

    public static int getBorder(Context context) {
        return isDarkTheme(context) 
                ? com.dancetime.app.R.color.dark_border 
                : com.dancetime.app.R.color.light_border;
    }

    public static int getTimeBg(Context context) {
        return isDarkTheme(context) 
                ? com.dancetime.app.R.color.dark_time_bg 
                : com.dancetime.app.R.color.light_time_bg;
    }

    public static int getTimeText(Context context) {
        return isDarkTheme(context) 
                ? com.dancetime.app.R.color.dark_time_text 
                : com.dancetime.app.R.color.light_time_text;
    }

    public static int getPracticeBg(Context context) {
        return isDarkTheme(context) 
                ? com.dancetime.app.R.color.dark_practice_bg 
                : com.dancetime.app.R.color.light_practice_bg;
    }
}
