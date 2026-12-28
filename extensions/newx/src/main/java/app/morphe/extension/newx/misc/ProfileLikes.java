/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.newx.misc;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;

import app.morphe.extension.newx.settings.NewXLogger;
import app.morphe.extension.newx.translation.TranslationHttp;

/**
 * The number of posts that accounts liked. X does not send it to NewX, so it comes from FxTwitter's
 * public API.
 */
final class ProfileLikes {
    private static final String PROFILE_ENDPOINT = "https://api.fxtwitter.com/";
    private static final int MAX_ACCOUNTS = 200;
    private static final long KEEP_MILLIS = 10 * 60 * 1000;
    private static final long KEEP_FAILURE_MILLIS = 60 * 1000;

    interface Source {
        long likesOf(long accountId, String screenName) throws IOException;
    }

    /** A null count is a request that failed. It is kept too, so that it isn't repeated at once. */
    private record Answer(Long count, long expiresAt) {
    }

    private final Source source;
    private final Executor background;
    private final Executor main;
    private final Map<Long, Answer> answers = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Answer> eldest) {
            return size() > MAX_ACCOUNTS;
        }
    };
    /** What to run when a request that is under way succeeds. */
    private final Map<Long, Runnable> pending = new HashMap<>();

    ProfileLikes(Source source, Executor background, Executor main) {
        this.source = source;
        this.background = background;
        this.main = main;
    }

    /**
     * Returns the known count, or null. When it is not known yet, requests it and then runs the
     * latest {@code onLoaded} given for the account on the main thread.
     */
    Long get(long accountId, String screenName, Runnable onLoaded) {
        if (screenName == null || screenName.isEmpty()) return null;
        synchronized (this) {
            Answer answer = answers.get(accountId);
            if (answer != null && System.currentTimeMillis() < answer.expiresAt) return answer.count;
            if (pending.put(accountId, onLoaded) != null) return answer == null ? null : answer.count;
        }
        background.execute(() -> load(accountId, screenName));
        return null;
    }

    private void load(long accountId, String screenName) {
        Long count = null;
        try {
            count = source.likesOf(accountId, screenName);
        } catch (IOException | RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to get the number of likes", exception);
        }
        long keepMillis = count == null ? KEEP_FAILURE_MILLIS : KEEP_MILLIS;
        Runnable onLoaded;
        synchronized (this) {
            answers.put(accountId, new Answer(count, System.currentTimeMillis() + keepMillis));
            onLoaded = pending.remove(accountId);
        }
        if (count != null && onLoaded != null) main.execute(onLoaded);
    }

    static long request(long accountId, String screenName) throws IOException {
        if (!screenName.matches("\\w+")) throw new IOException("Not a username");
        String response = TranslationHttp.get(
                PROFILE_ENDPOINT + screenName,
                Collections.singletonMap("User-Agent", "Mozilla/5.0")
        );
        return parse(response, accountId);
    }

    static long parse(String response, long accountId) throws IOException {
        try {
            JSONObject user = new JSONObject(response).getJSONObject("user");
            // A username can have moved to another account since X stored this profile.
            if (!String.valueOf(accountId).equals(user.getString("id"))) {
                throw new IOException("FxTwitter returned another account");
            }
            return user.getLong("likes");
        } catch (JSONException exception) {
            throw new IOException("Malformed FxTwitter response", exception);
        }
    }
}
