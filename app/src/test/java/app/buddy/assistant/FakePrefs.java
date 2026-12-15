package app.buddy.assistant;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

/** Preferences in memory, for the code that only needs those of a Context. */
final class FakePrefs {
    private FakePrefs() {
    }

    static Context context() {
        final Map<String, SharedPreferences> files = new HashMap<>();
        return new ContextWrapper(null) {
            @Override
            public Context getApplicationContext() {
                return this; // (the Android stub's answers null)
            }

            @Override
            public SharedPreferences getSharedPreferences(String name, int mode) {
                return files.computeIfAbsent(name, n -> prefs());
            }
        };
    }

    /** getX(key, fallback), contains, and an editor's putX, remove, apply and commit, on one map. */
    private static SharedPreferences prefs() {
        final Map<String, Object> map = new HashMap<>();
        ClassLoader l = FakePrefs.class.getClassLoader();
        SharedPreferences.Editor[] edit = new SharedPreferences.Editor[1];
        edit[0] = (SharedPreferences.Editor) Proxy.newProxyInstance(l, new Class<?>[]{SharedPreferences.Editor.class},
                (p, m, a) -> {
                    if (m.getName().startsWith("put")) map.put((String) a[0], a[1]);
                    else if ("remove".equals(m.getName())) map.remove((String) a[0]);
                    else if ("clear".equals(m.getName())) map.clear();
                    if (m.getReturnType() == boolean.class) return true;
                    return m.getReturnType() == void.class ? null : edit[0];
                });
        return (SharedPreferences) Proxy.newProxyInstance(l, new Class<?>[]{SharedPreferences.class}, (p, m, a) -> {
            if ("edit".equals(m.getName())) return edit[0];
            if ("contains".equals(m.getName())) return map.containsKey((String) a[0]);
            if ("getAll".equals(m.getName())) return map;
            return m.getName().startsWith("get") ? map.getOrDefault((String) a[0], a[1]) : null;
        });
    }
}
