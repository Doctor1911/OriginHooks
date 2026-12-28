package com.originhooks.app.xposed.handlers;

import android.content.Context;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import io.github.libxposed.api.XposedInterface;
import java.util.Calendar;
import java.util.Locale;

public final class WindowStyleWeatherHelper {
    public static final int SEASON_SPRING = 0;
    public static final int SEASON_SUMMER = 1;
    public static final int SEASON_AUTUMN = 2;
    public static final int SEASON_WINTER = 3;

    public static final int WEATHER_CLEAR   = 0;
    public static final int WEATHER_CLOUDY  = 1;
    public static final int WEATHER_RAIN    = 2;
    public static final int WEATHER_THUNDER = 3;
    public static final int WEATHER_SNOW    = 4;
    public static final int WEATHER_FOG     = 5;

    private static final Uri URI_CITYORDER = Uri.parse("content://com.vivo.weather.provider/cityorder");
    private static final long REFRESH_INTERVAL_MS = 15L * 60L * 1000L;

    public static final class WeatherState {
        public final int season;
        public final int weather;
        public final int tempC;
        public final boolean isNight;
        public final String rawCondition;

        public WeatherState(int season, int weather, int tempC, boolean isNight, String rawCondition) {
            this.season = season;
            this.weather = weather;
            this.tempC = tempC;
            this.isNight = isNight;
            this.rawCondition = rawCondition;
        }
    }

    public interface Listener {
        void onWeatherUpdated(WeatherState state);
    }

    private final XposedInterface module;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Context appCtx;
    private Listener listener;
    private ContentObserver observer;
    private volatile boolean started;
    private volatile WeatherState lastState;

    private final Runnable periodicRefresh = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            queryAsync();
            mainHandler.postDelayed(this, REFRESH_INTERVAL_MS);
        }
    };

    public WindowStyleWeatherHelper(XposedInterface module) {
        this.module = module;
    }

    public void start(Context context, Listener listener) {
        if (context == null) return;
        this.appCtx = context.getApplicationContext();
        this.listener = listener;
        if (started) {
            if (lastState != null && listener != null) {
                listener.onWeatherUpdated(lastState);
            }
            queryAsync();
            return;
        }
        started = true;
        try {
            observer = new ContentObserver(mainHandler) {
                @Override
                public void onChange(boolean selfChange) {
                    queryAsync();
                }
            };
            appCtx.getContentResolver().registerContentObserver(URI_CITYORDER, true, observer);
        } catch (Throwable ignored) {}
        queryAsync();
        mainHandler.removeCallbacks(periodicRefresh);
        mainHandler.postDelayed(periodicRefresh, REFRESH_INTERVAL_MS);
    }

    public void stop() {
        started = false;
        mainHandler.removeCallbacks(periodicRefresh);
        if (appCtx != null && observer != null) {
            try {
                appCtx.getContentResolver().unregisterContentObserver(observer);
            } catch (Throwable ignored) {}
        }
        observer = null;
        listener = null;
    }

    public void queryAsync() {
        final Context ctx = this.appCtx;
        if (ctx == null) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final WeatherState state = queryNow(ctx);
                lastState = state;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        Listener l = listener;
                        if (started && l != null) {
                            l.onWeatherUpdated(state);
                        }
                    }
                });
            }
        }, "OH-WeatherQuery").start();
    }

    private WeatherState queryNow(Context ctx) {
        int tempC = Integer.MIN_VALUE;
        int lowC = Integer.MIN_VALUE;
        int highC = Integer.MIN_VALUE;
        String codeStr = "";
        String condStr = "";
        String dateStr = "";

        Cursor cursor = null;
        try {
            cursor = ctx.getContentResolver().query(
                URI_CITYORDER,
                null,
                null,
                null,
                "orderid ASC"
            );
            if (cursor != null && cursor.moveToFirst()) {
                // Prefer the row marked local='local' if present
                int localIdx = cursor.getColumnIndex("local");
                boolean foundLocal = false;
                if (localIdx >= 0) {
                    do {
                        String loc = cursor.getString(localIdx);
                        if ("local".equalsIgnoreCase(loc)) {
                            foundLocal = true;
                            break;
                        }
                    } while (cursor.moveToNext());
                    if (!foundLocal) {
                        cursor.moveToFirst();
                    }
                }
                tempC = readIntCol(cursor, "temp", Integer.MIN_VALUE);
                lowC = readIntCol(cursor, "low", Integer.MIN_VALUE);
                highC = readIntCol(cursor, "high", Integer.MIN_VALUE);
                codeStr = readStrCol(cursor, "condition_real_code");
                condStr = readStrCol(cursor, "condition_real");
                dateStr = readStrCol(cursor, "currentdate");
            }
        } catch (Throwable t) {
            try {
                module.log(5, WindowStyleConfig.TAG + ".Weather", "Weather query fallback: " + t.getMessage());
            } catch (Throwable ignored) {}
        } finally {
            if (cursor != null) {
                try { cursor.close(); } catch (Throwable ignored) {}
            }
        }

        Calendar cal = Calendar.getInstance();
        int month = cal.get(Calendar.MONTH) + 1; // 1..12
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        if (dateStr.length() >= 7) {
            try {
                int parsedMonth = Integer.parseInt(dateStr.substring(5, 7));
                if (parsedMonth >= 1 && parsedMonth <= 12) month = parsedMonth;
            } catch (Throwable ignored) {}
        }
        boolean isNight = (hour >= 18 || hour < 6);
        int weather = classifyWeather(codeStr, condStr);
        int effectiveTemp = tempC;
        if (effectiveTemp == Integer.MIN_VALUE && lowC != Integer.MIN_VALUE && highC != Integer.MIN_VALUE) {
            effectiveTemp = (lowC + highC) / 2;
        }
        int season = classifySeason(month, effectiveTemp, weather);

        try {
            module.log(4, WindowStyleConfig.TAG + ".Weather",
                "Resolved 4-Seasons: season=" + season + " weather=" + weather
                + " temp=" + effectiveTemp + "C month=" + month + " night=" + isNight
                + " code=" + codeStr + " cond=" + condStr);
        } catch (Throwable ignored) {}

        return new WeatherState(season, weather, effectiveTemp, isNight, condStr);
    }

    private int readIntCol(Cursor c, String name, int fallback) {
        int idx = c.getColumnIndex(name);
        if (idx < 0 || c.isNull(idx)) return fallback;
        try {
            return Integer.parseInt(c.getString(idx).trim());
        } catch (Throwable ignored) {
            try { return c.getInt(idx); } catch (Throwable ignored2) { return fallback; }
        }
    }

    private String readStrCol(Cursor c, String name) {
        int idx = c.getColumnIndex(name);
        if (idx < 0 || c.isNull(idx)) return "";
        String s = c.getString(idx);
        return s != null ? s.trim() : "";
    }

    private int classifyWeather(String codeStr, String condStr) {
        String lower = condStr.toLowerCase(Locale.ROOT);

        // Text-first overrides for unambiguous conditions (locale-independent)
        if (lower.contains("tuyết") || lower.contains("snow") || lower.contains("雪") || lower.contains("sleet")
                || lower.contains("снег") || lower.contains("снеж") || lower.contains("метел")
                || lower.contains("порош") || lower.contains("гололед") || lower.contains("гололёд")
                || lower.contains("град") || lower.contains("ледян")) {
            return WEATHER_SNOW;
        }
        if (lower.contains("dông") || lower.contains("giông") || lower.contains("sấm") || lower.contains("chớp")
                || lower.contains("thunder") || lower.contains("storm") || lower.contains("雷")
                || lower.contains("гроз") || lower.contains("молни")) {
            return WEATHER_THUNDER;
        }
        if (lower.contains("mưa") || lower.contains("rain") || lower.contains("drizzle") || lower.contains("shower")
                || lower.contains("雨") || lower.contains("дожд") || lower.contains("ливень")
                || lower.contains("морос") || lower.contains("изморозь")) {
            return WEATHER_RAIN;
        }
        if (lower.contains("sương") || lower.contains("mù") || lower.contains("fog") || lower.contains("mist")
                || lower.contains("haze") || lower.contains("雾") || lower.contains("霾")
                || lower.contains("туман") || lower.contains("мгла") || lower.contains("дымк")) {
            return WEATHER_FOG;
        }
        if (lower.contains("mây") || lower.contains("u ám") || lower.contains("cloud") || lower.contains("overcast")
                || lower.contains("阴") || lower.contains("多云")
                || lower.contains("облач") || lower.contains("пасмурн")) {
            return WEATHER_CLOUDY;
        }
        if (lower.contains("nắng") || lower.contains("quang") || lower.contains("sunny") || lower.contains("clear")
                || lower.contains("晴") || lower.contains("ясно") || lower.contains("солнечн")) {
            return WEATHER_CLEAR;
        }

        // Vivo / CMA numeric condition codes fallback (1..33, see condition_arrays)
        String rawCode = codeStr.trim();
        if (!rawCode.isEmpty()) {
            try {
                int code = Integer.parseInt(rawCode);
                if (code >= 1 && code <= 33) {
                    if (code == 5 || code == 6) return WEATHER_THUNDER;
                    if (code == 4 || (code >= 8 && code <= 13) || code == 20 || (code >= 22 && code <= 26)) {
                        return WEATHER_RAIN;
                    }
                    if (code == 7 || (code >= 14 && code <= 18) || (code >= 27 && code <= 29)) {
                        return WEATHER_SNOW;
                    }
                    if (code == 19 || (code >= 30 && code <= 33)) return WEATHER_FOG;
                    if (code == 2 || code == 3) return WEATHER_CLOUDY;
                    return WEATHER_CLEAR;
                }
            } catch (Throwable ignored) {}
        }

        // Vivo foreign condition code table: a_1..a_44 (condition_foreign_arrays)
        if (rawCode.startsWith("a_") || rawCode.startsWith("A_")) {
            try {
                int code = Integer.parseInt(rawCode.substring(2));
                if (code == 1 || code == 2 || code == 3 || code == 5 || code == 9 || code == 10
                        || code == 27 || code == 28 || code == 30 || code == 31 || code == 32
                        || code == 33 || code == 34 || code == 37) {
                    return WEATHER_CLEAR;
                }
                if (code == 15 || code == 16 || code == 17 || code == 41 || code == 42) {
                    return WEATHER_THUNDER;
                }
                if (code == 12 || code == 13 || code == 14 || code == 18 || code == 26
                        || code == 39 || code == 40) {
                    return WEATHER_RAIN;
                }
                if (code == 19 || code == 20 || code == 21 || code == 22 || code == 23
                        || code == 24 || code == 25 || code == 29 || code == 43 || code == 44) {
                    return WEATHER_SNOW;
                }
                if (code == 11) return WEATHER_FOG;
                if (code == 4 || code == 6 || code == 7 || code == 8 || code == 35 || code == 36 || code == 38) {
                    return WEATHER_CLOUDY;
                }
            } catch (Throwable ignored) {}
        }
        return WEATHER_CLEAR;
    }

    private int classifySeason(int month, int tempC, int weather) {
        // Detect season purely from Weather app temperature + date (no weather-condition overlay)
        if (tempC != Integer.MIN_VALUE) {
            if (tempC <= 16) return SEASON_WINTER;
            if (tempC >= 29) return SEASON_SUMMER;
            if (month == 12 || month == 1 || month == 2) {
                return tempC <= 20 ? SEASON_WINTER : SEASON_SPRING;
            }
            if (month >= 3 && month <= 5) {
                return tempC >= 27 ? SEASON_SUMMER : SEASON_SPRING;
            }
            if (month >= 6 && month <= 8) {
                return SEASON_SUMMER;
            }
            return tempC >= 27 ? SEASON_SUMMER : SEASON_AUTUMN;
        }
        // Calendar fallback if weather temp unavailable
        if (month == 12 || month <= 2) return SEASON_WINTER;
        if (month <= 5) return SEASON_SPRING;
        if (month <= 8) return SEASON_SUMMER;
        return SEASON_AUTUMN;
    }
}
