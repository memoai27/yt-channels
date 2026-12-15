package com.ahmed.ytchannels;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the list of followed channels (id + name) and the last seen video id per
 * channel, in SharedPreferences. The list is stored as a JSON array string.
 */
public final class ChannelStore {

    public static final class Channel {
        public final String id;
        public final String name;

        public Channel(String id, String name) {
            this.id = id;
            this.name = (name == null || name.trim().isEmpty()) ? id : name.trim();
        }
    }

    private static final String PREFS_NAME = "yt_channels_store";
    private static final String KEY_LIST = "channels";
    private static final String KEY_LAST_PREFIX = "last_";

    private final SharedPreferences prefs;

    public ChannelStore(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static ChannelStore get(Context context) {
        return new ChannelStore(context);
    }

    public List<Channel> all() {
        List<Channel> out = new ArrayList<>();
        String raw = prefs.getString(KEY_LIST, "[]");
        try {
            JSONArray arr = new JSONArray(raw == null ? "[]" : raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String id = o.optString("id", "");
                if (id.isEmpty()) {
                    continue;
                }
                out.add(new Channel(id, o.optString("name", id)));
            }
        } catch (Exception ignored) {
            // A broken blob should not break the app; start from an empty view.
        }
        return out;
    }

    public void saveAll(List<Channel> list) {
        JSONArray arr = new JSONArray();
        for (Channel c : list) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", c.id);
                o.put("name", c.name);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        prefs.edit().putString(KEY_LIST, arr.toString()).apply();
    }

    public boolean contains(String channelId) {
        for (Channel c : all()) {
            if (c.id.equals(channelId)) {
                return true;
            }
        }
        return false;
    }

    public void add(Channel channel) {
        List<Channel> list = all();
        for (Channel c : list) {
            if (c.id.equals(channel.id)) {
                return;
            }
        }
        list.add(channel);
        saveAll(list);
    }

    public void remove(String channelId) {
        List<Channel> keep = new ArrayList<>();
        for (Channel c : all()) {
            if (!c.id.equals(channelId)) {
                keep.add(c);
            }
        }
        saveAll(keep);
        prefs.edit().remove(KEY_LAST_PREFIX + channelId).apply();
    }

    public void rename(String channelId, String name) {
        List<Channel> list = all();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(channelId)) {
                list.set(i, new Channel(channelId, name));
                saveAll(list);
                return;
            }
        }
    }

    /** The last video id we already know about, or null when the channel is brand new. */
    public String lastSeen(String channelId) {
        String value = prefs.getString(KEY_LAST_PREFIX + channelId, null);
        return (value == null || value.isEmpty()) ? null : value;
    }

    public void setLastSeen(String channelId, String videoId) {
        if (videoId == null || videoId.isEmpty()) {
            return;
        }
        prefs.edit().putString(KEY_LAST_PREFIX + channelId, videoId).apply();
    }
}
