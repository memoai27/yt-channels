package com.ahmed.ytchannels;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Checks every saved channel's RSS feed every 15 minutes (the shortest interval
 * WorkManager allows) and posts one notification per new video.
 */
public class NewVideoWorker extends Worker {

    public static final String NOTIFICATION_CHANNEL_ID = "new_videos";
    private static final String WORK_NAME = "check_new_videos";
    private static final int MAX_NOTIFICATIONS_PER_CHANNEL = 5;

    public NewVideoWorker(Context context, WorkerParameters params) {
        super(context, params);
    }

    public static void schedule(Context context) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        PeriodicWorkRequest request =
                new PeriodicWorkRequest.Builder(NewVideoWorker.class, 15, TimeUnit.MINUTES)
                        .setConstraints(constraints)
                        .build();

        try {
            WorkManager.getInstance(context.getApplicationContext())
                    .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request);
        } catch (Exception ignored) {
        }
    }

    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        ensureChannel(context);

        ChannelStore store = ChannelStore.get(context);
        List<ChannelStore.Channel> channels = store.all();

        for (ChannelStore.Channel channel : channels) {
            try {
                checkChannel(context, store, channel);
            } catch (Exception ignored) {
                // Skip this channel this round and try again on the next run.
            }
        }
        return Result.success();
    }

    private void checkChannel(Context context, ChannelStore store, ChannelStore.Channel channel) {
        List<Rss.Video> videos = Rss.fetchFeed(channel.id);
        if (videos.isEmpty()) {
            return;
        }

        Rss.Video newest = videos.get(0);
        for (Rss.Video video : videos) {
            if (video.published > newest.published) {
                newest = video;
            }
        }

        String lastSeen = store.lastSeen(channel.id);
        if (lastSeen == null) {
            // First time we see this channel: remember the newest video, notify nothing.
            store.setLastSeen(channel.id, newest.videoId);
            return;
        }
        if (lastSeen.equals(newest.videoId)) {
            return;
        }

        List<Rss.Video> fresh = new ArrayList<>();
        for (Rss.Video video : videos) {
            if (video.videoId.equals(lastSeen)) {
                break;
            }
            fresh.add(video);
            if (fresh.size() >= MAX_NOTIFICATIONS_PER_CHANNEL) {
                break;
            }
        }
        if (fresh.isEmpty()) {
            fresh.add(newest);
        }

        for (Rss.Video video : fresh) {
            notifyVideo(context, channel, video);
        }
        store.setLastSeen(channel.id, newest.videoId);
    }

    private void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription(context.getString(R.string.notif_channel_description));
        manager.createNotificationChannel(channel);
    }

    private void notifyVideo(Context context, ChannelStore.Channel channel, Rss.Video video) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (context.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != PackageManager.PERMISSION_GRANTED) {
                return;
            }
        }

        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }

        Intent intent = new Intent(context, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_VIDEO_ID, video.videoId);
        intent.putExtra(PlayerActivity.EXTRA_VIDEO_TITLE, video.title);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        int requestCode = Math.abs(video.videoId.hashCode());
        PendingIntent pendingIntent =
                PendingIntent.getActivity(context, requestCode, intent, flags);

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(context, NOTIFICATION_CHANNEL_ID);
        } else {
            builder = new Notification.Builder(context);
        }
        builder.setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(channel.name)
                .setContentText(video.title)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setChannelId(NOTIFICATION_CHANNEL_ID);
        }

        try {
            manager.notify(Math.abs(video.videoId.hashCode()), builder.build());
        } catch (Exception ignored) {
        }
    }
}
