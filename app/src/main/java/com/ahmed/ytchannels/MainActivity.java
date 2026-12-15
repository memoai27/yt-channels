package com.ahmed.ytchannels;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The main screen: the list of followed channels, and a combined feed of the latest
 * videos from all of them. Everything that touches the network runs off the main thread.
 */
public class MainActivity extends Activity {

    private static final int MAX_FEED_ITEMS = 60;
    private static final int REQUEST_NOTIFICATIONS = 1001;

    private ChannelStore store;
    private LinearLayout channelsContainer;
    private LinearLayout feedContainer;
    private TextView emptyChannels;
    private TextView emptyFeed;
    private TextView statusText;
    private ProgressBar progress;

    private final List<Rss.Video> feedVideos = new ArrayList<>();
    private volatile boolean loadingFeed = false;
    private volatile boolean resolving = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        store = ChannelStore.get(this);
        channelsContainer = findViewById(R.id.channelsContainer);
        feedContainer = findViewById(R.id.feedContainer);
        emptyChannels = findViewById(R.id.emptyChannels);
        emptyFeed = findViewById(R.id.emptyFeed);
        statusText = findViewById(R.id.statusText);
        progress = findViewById(R.id.progress);

        findViewById(R.id.addButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showAddDialog();
            }
        });
        findViewById(R.id.refreshButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                refreshFeed();
            }
        });

        askNotificationPermission();
        NewVideoWorker.schedule(this);

        renderChannels();
        refreshFeed();
    }

    // ------------------------------------------------------------ permissions

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},
                        REQUEST_NOTIFICATIONS);
            }
        }
    }

    // ------------------------------------------------------------- add channel

    private void showAddDialog() {
        if (resolving) {
            return;
        }
        int pad = dp(16);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, pad);

        final EditText input = new EditText(this);
        input.setHint(R.string.add_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_add_title)
                .setView(box)
                .setPositiveButton(R.string.add, (dialog, which) ->
                        resolveAndConfirm(input.getText().toString()))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void resolveAndConfirm(final String raw) {
        final String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return;
        }
        resolving = true;
        setStatus(getString(R.string.resolving), true);

        new Thread(new Runnable() {
            @Override
            public void run() {
                ChannelStore.Channel resolved = null;
                try {
                    resolved = Rss.resolve(value);
                } catch (Exception ignored) {
                    resolved = null;
                }
                final ChannelStore.Channel channel = resolved;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        resolving = false;
                        setStatus("", false);
                        if (channel == null) {
                            toast(getString(R.string.error_generic));
                            return;
                        }
                        confirmChannel(channel);
                    }
                });
            }
        }).start();
    }

    private void confirmChannel(final ChannelStore.Channel channel) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.confirm_title)
                .setMessage(channel.name + "\n" + channel.id)
                .setPositiveButton(R.string.yes, (dialog, which) -> {
                    if (store.contains(channel.id)) {
                        toast(getString(R.string.channel_exists));
                        return;
                    }
                    store.add(channel);
                    renderChannels();
                    toast(getString(R.string.added));
                    refreshFeed();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmDelete(final ChannelStore.Channel channel) {
        new AlertDialog.Builder(this)
                .setTitle(channel.name)
                .setMessage(R.string.delete_confirm)
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    store.remove(channel.id);
                    renderChannels();
                    refreshFeed();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // --------------------------------------------------------------- channels

    private void renderChannels() {
        channelsContainer.removeAllViews();
        List<ChannelStore.Channel> channels = store.all();
        emptyChannels.setVisibility(channels.isEmpty() ? View.VISIBLE : View.GONE);

        for (int i = 0; i < channels.size(); i++) {
            final ChannelStore.Channel channel = channels.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));

            TextView name = new TextView(this);
            name.setText(channel.name);
            name.setTextSize(16);
            name.setTextColor(Color.rgb(33, 33, 33));
            row.addView(name, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button delete = new Button(this);
            delete.setText(R.string.delete);
            delete.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    confirmDelete(channel);
                }
            });
            row.addView(delete, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            channelsContainer.addView(row);
        }
    }

    // ------------------------------------------------------------------- feed

    private void refreshFeed() {
        if (loadingFeed) {
            return;
        }
        final List<ChannelStore.Channel> channels = store.all();
        if (channels.isEmpty()) {
            feedVideos.clear();
            renderFeed();
            return;
        }

        loadingFeed = true;
        setStatus(getString(R.string.loading), true);

        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Rss.Video> collected = new ArrayList<>();
                for (ChannelStore.Channel channel : channels) {
                    List<Rss.Video> videos = Rss.fetchFeed(channel.id);
                    for (Rss.Video video : videos) {
                        String name = video.channelName.isEmpty()
                                ? channel.name : video.channelName;
                        collected.add(new Rss.Video(video.videoId, video.title, name,
                                channel.id, video.published));
                    }
                }
                Collections.sort(collected, new Comparator<Rss.Video>() {
                    @Override
                    public int compare(Rss.Video a, Rss.Video b) {
                        return Long.compare(b.published, a.published);
                    }
                });
                if (collected.size() > MAX_FEED_ITEMS) {
                    collected.subList(MAX_FEED_ITEMS, collected.size()).clear();
                }

                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        feedVideos.clear();
                        feedVideos.addAll(collected);
                        renderFeed();
                        loadingFeed = false;
                        setStatus("", false);
                    }
                });
            }
        }).start();
    }

    private void renderFeed() {
        feedContainer.removeAllViews();
        emptyFeed.setVisibility(feedVideos.isEmpty() ? View.VISIBLE : View.GONE);

        SimpleDateFormat dateFormat = new SimpleDateFormat("d MMM yyyy", new Locale("ar"));

        for (int i = 0; i < feedVideos.size(); i++) {
            final Rss.Video video = feedVideos.get(i);

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(2), dp(10), dp(2), dp(10));

            TextView title = new TextView(this);
            title.setText(video.title.isEmpty() ? video.videoId : video.title);
            title.setTextSize(16);
            title.setTextColor(Color.rgb(33, 33, 33));
            item.addView(title);

            TextView meta = new TextView(this);
            String date = video.published > 0
                    ? dateFormat.format(new Date(video.published)) : "";
            meta.setText(date.isEmpty() ? video.channelName : video.channelName + " · " + date);
            meta.setTextSize(13);
            meta.setTextColor(Color.rgb(117, 117, 117));
            meta.setPadding(0, dp(3), 0, 0);
            item.addView(meta);

            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    openPlayer(video);
                }
            });

            feedContainer.addView(item);

            View divider = new View(this);
            divider.setBackgroundColor(Color.rgb(238, 238, 238));
            feedContainer.addView(divider, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
    }

    private void openPlayer(Rss.Video video) {
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_VIDEO_ID, video.videoId);
        intent.putExtra(PlayerActivity.EXTRA_VIDEO_TITLE, video.title);
        startActivity(intent);
    }

    // ----------------------------------------------------------------- helpers

    private void setStatus(String message, boolean busy) {
        if (statusText != null) {
            statusText.setText(message == null ? "" : message);
        }
        if (progress != null) {
            progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
