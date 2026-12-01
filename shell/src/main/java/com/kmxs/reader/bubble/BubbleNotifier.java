package com.kmxs.reader.bubble;

import android.Manifest;
import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;
import android.util.Log;

import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.Person;
import androidx.core.content.LocusIdCompat;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import com.kmxs.reader.ShellApp;
import com.kmxs.reader.R;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * 会话气泡。targetSdk 30+ 必须是 MessagingStyle + 长期快捷方式，后台才会被系统当成可气泡通知。
 */
public final class BubbleNotifier {

    public static final String TAG = "myTag";
    public static final String CHANNEL_ID = "ghost_bubble";
    public static final String SHORTCUT_ID = "bubble";
    public static final long INTERVAL_MS = 25_000L;
    public static final String ONGOING_CHANNEL_ID = "ghost_bubble_ongoing";
    public static final int NOTIFICATION_ID = 0xB0BB1E;

    private static final int MAX_MESSAGES = 6;
    private static long lastTimeBubble = 0L;
    private static String lastBubbleTitle = "";

    private static final Object LOCK = new Object();
    private static final Deque<BubbleMessage> messages = new ArrayDeque<>();
    private static final List<TextListener> listeners = new ArrayList<>();
    private static int sequence;

    private BubbleNotifier() {
    }

    public interface TextListener {
        void onRefresh();
    }

    public static void addListener(TextListener listener) {
        if (listener == null) {
            return;
        }
        synchronized (LOCK) {
            if (!listeners.contains(listener)) {
                listeners.add(listener);
            }
        }
    }

    public static void removeListener(TextListener listener) {
        synchronized (LOCK) {
            listeners.remove(listener);
        }
    }


    public static List<BubbleMessage> recentMessages() {
        synchronized (LOCK) {
            return new ArrayList<>(messages);
        }
    }

    public static boolean isAppForeground() {
        ActivityManager.RunningAppProcessInfo info = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(info);
        return info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    public static void ensureChannels(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        NotificationChannel bubble = new NotificationChannel(
                CHANNEL_ID, "Bubble", NotificationManager.IMPORTANCE_HIGH);
        bubble.setDescription("bubble");
        bubble.setAllowBubbles(true);
        bubble.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(bubble);

        NotificationChannel ongoing = new NotificationChannel(
                ONGOING_CHANNEL_ID, "Bubble", NotificationManager.IMPORTANCE_LOW);
        ongoing.setDescription("Keeps the bubble timer alive in background");
        ongoing.setShowBadge(false);
        manager.createNotificationChannel(ongoing);
    }

    public static void check(Context context, boolean expand) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Log.w(TAG, "bubble requires API 29+");
            return;
        }
        long offset = System.currentTimeMillis() - lastTimeBubble;
        if (offset <= BubbleNotifier.INTERVAL_MS) {
            return;
        }
        Context app = context.getApplicationContext();
        ensureChannels(app);
        int seq;
        synchronized (LOCK) {
            seq = ++sequence;
        }
        BubbleMessage item = new BubbleMessage();
        item.type = Math.floorMod(seq, 5);
//        item.title = new SimpleDateFormat("mm:ss", Locale.getDefault()).format(new Date());
        item.title = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        item.subTitle = String.valueOf(seq);
        item.partner = "Other";
        item.drawable = BubbleStyle.drawableFor(item.type);
        enqueue(app, item, expand);
    }

    public static void show(String method, String title) {
        show(method, title, "");
    }

    public static void show(String method, String title, String subTitle) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Log.w(TAG, "bubble requires API 29+");
            return;
        }
        if (title == null){
            title = "";
        }
        if (subTitle == null){
            subTitle = "";
        }
        if (TextUtils.isEmpty(title) && TextUtils.isEmpty(subTitle)){
            return;
        }
        Context app = ShellApp.context();
        ensureChannels(app);
        synchronized (LOCK) {
            sequence++;
        }
        BubbleMessage item = new BubbleMessage();
        item.type = BubbleStyle.typeForMethod(method);
        item.title = title;
        item.subTitle = subTitle;
        item.partner = BubbleStyle.partnerFor(item.type);
        item.drawable = BubbleStyle.drawableFor(item.type);
        enqueue(app, item, false);
    }

    private static void enqueue(Context app, BubbleMessage item, boolean expand) {
        Deque<BubbleMessage> lines;
        List<TextListener> snapshot;
        String text = item.title == null ? "" : item.title;
        synchronized (LOCK) {
            if (item.time <= 0L) {
                item.time = System.currentTimeMillis();
            }
            messages.addLast(item);
            while (messages.size() > MAX_MESSAGES) {
                messages.removeFirst();
            }

            lines = new ArrayDeque<>(messages);
            snapshot = new ArrayList<>(listeners);
        }
        publish(app, lines);
        for (TextListener listener : snapshot) {
            listener.onRefresh();
        }
    }


    public static void cancel(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancel(NOTIFICATION_ID);
        }
    }

    private static String appTailForTitle(String label) {
        if (TextUtils.isEmpty(label)) {
            return label;
        }
        int x = label.lastIndexOf('x');
        if (x < 0 || x == label.length() - 1) {
            return label + "x1";
        }
        int number = 0;
        for (int i = x + 1; i < label.length(); i++) {
            char c = label.charAt(i);
            if (c < '0' || c > '9') {
                return label + "x1";
            }
            number = number * 10 + (c - '0');
            if (number > 99) {
                number = 99;
            }
        }
        int next = Math.min(number + 1, 99);
        return label.substring(0, x) + "x" + next;
    }

    private static void publish(Context context, Deque<BubbleMessage> lines) {

        BubbleMessage latest = lines.peekLast();
        String title = latest.title;
        String subTitle = latest.subTitle;
        if (TextUtils.isEmpty(title)) {
            return;
        }
        if (title.equals(lastBubbleTitle)) {
            title = appTailForTitle(title);
        }
//        Log.i("myTag", "publish: label:" + title);
        lastBubbleTitle = title;

        lastTimeBubble = System.currentTimeMillis();

//        String conversationId = String.valueOf(System.currentTimeMillis());
        Person self = new Person.Builder().setName("Me").setKey("me").build();
        Person partner = BubbleStyle.getPerson(latest);
//        String shortcutId = "chat_" + conversationId;
        String shortcutId = BubbleNotifier.SHORTCUT_ID;

        Intent targetIntent = new Intent(context, BubbleActivity.class);
        targetIntent.setAction(Intent.ACTION_VIEW);
//        targetIntent.setData(Uri.parse("bubble://chat/" + conversationId));
//        targetIntent.putExtra("conversation_id", conversationId);

        Person person = new Person.Builder().setName("from").setImportant(true).build();


        IconCompat iconCompat = IconCompat.createWithResource(ShellApp.context(), R.drawable.person_app);
        int action = latest == null ? 0 : latest.type;
//        String label = BubbleStyle.labelFor(action);
//        label = "["+label+"]";
        int res = BubbleStyle.drawableFor(action);
//        ShortcutInfoCompat shortcutOld = BubbleStyle.shortcutInfo(context, partner, action);
//        iconCompat = shortcutOld.getIcon();
//        String subTitle = "[" + sequence + "]";
//        if (action % 2  == 1){
//            subTitle = "";
//        }
        iconCompat = IconUtils.createIconWithText(ShellApp.context(), res, title, subTitle);

        ShortcutInfoCompat.Builder shortcutBuilder = new ShortcutInfoCompat.Builder(context, shortcutId)
                .setLongLived(true)
                .setShortLabel("Bubble")
                .setLongLabel("Bubble")
                .setIcon(iconCompat)
                .setIntent(new Intent(context, BubbleActivity.class).setAction(Intent.ACTION_VIEW))
                .setPerson(partner);

        ShortcutInfoCompat shortcut = shortcutBuilder.build();
        ShortcutManagerCompat.pushDynamicShortcut(context, shortcut);  // 每次都 push，解决后台问题

//        int requestCode = conversationId.hashCode();  // 稳定且唯一
        int requestCode = BubbleNotifier.SHORTCUT_ID.hashCode();  // 稳定且唯一
        PendingIntent bubblePendingIntent = PendingIntent.getActivity(
                context,
                requestCode,
                targetIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE
        );
        long now = System.currentTimeMillis();

        // 5. 构建 BubbleMetadata
        NotificationCompat.BubbleMetadata.Builder bubbleBuilder =
                new NotificationCompat.BubbleMetadata.Builder(bubblePendingIntent,
                        IconCompat.createWithResource(context, R.drawable.person_allin))
                        .setAutoExpandBubble(false)
                        .setDesiredHeight(60)
                        .setSuppressNotification(false);  // 根据需求调整

        NotificationCompat.BubbleMetadata bubbleMetadata = bubbleBuilder.build();

        String textTitle = title;
        if (!TextUtils.isEmpty(subTitle)) {
            textTitle = title + ": " + subTitle;
        }
        NotificationCompat.MessagingStyle style = new NotificationCompat.MessagingStyle(self).setConversationTitle("Title");
        style.addMessage(textTitle, now, BubbleStyle.getPerson(latest));

        // 6. 构建通知
        NotificationCompat.Builder notificationBuilder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.person_allin)
                .setContentTitle("title")
                .setContentText("message")
                .setShortcutId(shortcutId)                 // 必须与上面一致
                .setBubbleMetadata(bubbleMetadata)
                .addPerson(person)
                .setStyle(style)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setOnlyAlertOnce(true)
                .setAutoCancel(false);                     // 气泡场景通常不自动取消

        if (ActivityCompat.checkSelfPermission(ShellApp.context(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        NotificationManagerCompat notificationManager = NotificationManagerCompat.from(context);
//        int notificationId = conversationId.hashCode();
//        notificationManager.notify(notificationId, notificationBuilder.build());
//        notificationManager.cancel(NOTIFICATION_ID);
        notificationManager.notify(NOTIFICATION_ID, notificationBuilder.build());
    }

    private static void publish3(Context context, Deque<BubbleMessage> lines, String text, boolean expand) {

        Person self = new Person.Builder()
                .setName("Me")
                .setKey("me")
                .build();

        BubbleMessage latest = lines.peekLast();
        int action = latest == null ? 0 : latest.type;

        Person partner = BubbleStyle.getPerson(latest);

        ShortcutInfoCompat shortcut = BubbleStyle.shortcutInfo(context, partner, action);
        ShortcutManagerCompat.pushDynamicShortcut(context, shortcut);

        long now = System.currentTimeMillis();
        NotificationCompat.MessagingStyle style = new NotificationCompat.MessagingStyle(self).setConversationTitle("Title");
        style.addMessage(latest.title, now, BubbleStyle.getPerson(latest));
//        int index = 0;
//        int count = lines.size();
//        for (BubbleMessage line : lines) {
//            long when = now - (count - index - 1) * 1000L;
//            String body = line.message == null ? "" : line.message;
//            style.addMessage(body, when, BubbleStyle.getPerson(line));
//            index++;
//        }


        Intent targetIntent = new Intent(context, BubbleActivity.class);
        targetIntent.setAction(Intent.ACTION_VIEW);
        PendingIntent bubblePendingIntent = PendingIntent.getActivity(
                context,
                1000,
                targetIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE
        );

        NotificationCompat.BubbleMetadata.Builder bubbleBuilder =
                new NotificationCompat.BubbleMetadata.Builder(bubblePendingIntent,
                        IconCompat.createWithResource(ShellApp.context(), R.drawable.person_allin))
                        .setDesiredHeight(60)
                        .setSuppressNotification(false);  // 根据需求调整

        NotificationCompat.BubbleMetadata metadata = bubbleBuilder.build();


//        NotificationCompat.BubbleMetadata metadata = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
//            metadata = new NotificationCompat.BubbleMetadata.Builder(BubbleStyle.SHORTCUT_ID)
//                    .setDesiredHeight(60)
//                    .setAutoExpandBubble(false)
//                    .setSuppressNotification(false)
//                    .build();
        } else {

        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_bubble)
                .setContentTitle("Title")
                .setContentText(text)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setStyle(style)
                .addPerson(partner)
                .setShowWhen(true)
                .setWhen(now)
                .setOnlyAlertOnce(false)
                .setBubbleMetadata(metadata);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setLocusId(new LocusIdCompat(BubbleNotifier.SHORTCUT_ID));
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setShortcutId(BubbleNotifier.SHORTCUT_ID);
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, builder.build());
        }
    }


    private static NotificationCompat.BubbleMetadata bubbleMetadata(Context context, boolean expand) {
        Intent intent = new Intent(context, BubbleActivity.class);
        intent.setAction(Intent.ACTION_VIEW);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }
        PendingIntent pending = PendingIntent.getActivity(context, 0, intent, flags);
//        return new NotificationCompat.BubbleMetadata.Builder()
//                .setDesiredHeight(60)
//                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_bubble))
//                .setIntent(pending)
//                .setAutoExpandBubble(false)
//                .setSuppressNotification(false)
//                .build();

        return new NotificationCompat.BubbleMetadata.Builder(BubbleNotifier.SHORTCUT_ID)
                .setDesiredHeight(60)
//                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_bubble))
//                .setIntent(pending)
                .setAutoExpandBubble(false)
                .setSuppressNotification(false)
                .build();


//        return new Notification.BubbleMetadata.Builder("")
//                .setDesiredHeight(60)
//                .setIcon(Icon.createWithResource(context, R.drawable.ic_bubble))
//                .setAutoExpandBubble(expand)
//                .setSuppressNotification(expand)
//                .build();
    }
}
