package com.kmxs.reader.bubble;//package com.kmxs.reader.bubble;
//
//import android.app.Notification;
//import android.app.PendingIntent;
//import android.app.Service;
//import android.content.Context;
//import android.content.Intent;
//import android.content.pm.ServiceInfo;
//import android.graphics.drawable.Icon;
//import android.os.Build;
//import android.os.Handler;
//import android.os.HandlerThread;
//import android.os.IBinder;
//import android.os.Looper;
//import android.os.PowerManager;
//import android.os.SystemClock;
//import android.util.Log;
//
//import com.kmxs.reader.App;
//import com.kmxs.reader.R;
//
///**
// * 前台服务保住进程。已在前台时直接发气泡；在后台时用 root 拉起跳板页，让自动展开不被系统剥掉。
// */
//public class BubbleService extends Service {
//
//    public static final String ACTION_START = "com.yhpl.ghost.bubble.START";
//    public static final String ACTION_STOP = "com.yhpl.ghost.bubble.STOP";
//    private static final int ONGOING_ID = 0xB0BB1F;
//    public final static boolean FLAG_TICK_5SEC = false;
////public static final long INTERVAL_MS = 5_000L;
//
//    private static volatile boolean running;
//
//    private HandlerThread thread;
//    private Handler worker;
//    private PowerManager.WakeLock wakeLock;
//    private final Handler main = new Handler(Looper.getMainLooper());
//
//    public static boolean isRunning() {
//        return running;
//    }
//
//    public static void start(Context context) {
//        if (!FLAG_TICK_5SEC){
//            return;
//        }
//        Intent intent = new Intent(context, BubbleService.class).setAction(ACTION_START);
//        context.startForegroundService(intent);
//    }
//
//    public static void stop(Context context) {
//        if (!FLAG_TICK_5SEC){
//            return;
//        }
//        context.startService(new Intent(context, BubbleService.class).setAction(ACTION_STOP));
//    }
//
//    private final Runnable tick = new Runnable() {
//        @Override
//        public void run() {
//            if (!running) {
//                return;
//            }
//            long started = SystemClock.uptimeMillis();
//            try {
//                if (BubbleNotifier.isAppForeground()) {
//                    BubbleNotifier.check(BubbleService.this, false);
//                    log("show foreground");
//                } else if (BubbleTrampoline.launch(BubbleService.this)) {
//                    log("show via root trampoline");
//                } else {
//                    BubbleNotifier.check(BubbleService.this, false);
//                    log("show background fallback");
//                }
//            } catch (RuntimeException e) {
//                Log.e(BubbleNotifier.TAG, "bubble tick failed", e);
//                log("show failed: " + e.getMessage());
//            }
//            if (!running || worker == null) {
//                return;
//            }
//            long delay = INTERVAL_MS - (SystemClock.uptimeMillis() - started);
//            worker.postDelayed(this, Math.max(0L, delay));
//        }
//    };
//
//    @Override
//    public IBinder onBind(Intent intent) {
//        return null;
//    }
//
//    @Override
//    public int onStartCommand(Intent intent, int flags, int startId) {
//        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
//            running = false;
//            BubbleNotifier.cancel(this);
//            stopForeground(STOP_FOREGROUND_REMOVE);
//            stopSelf();
//            log("stopped");
//            return START_NOT_STICKY;
//        }
//        if (running) {
//            return START_STICKY;
//        }
//        try {
//            becomeForeground();
//        } catch (RuntimeException e) {
//            Log.e(BubbleNotifier.TAG, "bubble foreground failed", e);
//            log("foreground failed: " + e.getMessage());
//            stopSelf();
//            return START_NOT_STICKY;
//        }
//        running = true;
//        acquireWakeLock();
//        thread = new HandlerThread("bubble-tick");
//        thread.start();
//        worker = new Handler(thread.getLooper());
//        worker.post(tick);
//        log("started");
//        return START_STICKY;
//    }
//
//    @Override
//    public void onDestroy() {
//        running = false;
//        if (worker != null) {
//            worker.removeCallbacksAndMessages(null);
//        }
//        if (thread != null) {
//            thread.quitSafely();
//            thread = null;
//            worker = null;
//        }
//        if (wakeLock != null && wakeLock.isHeld()) {
//            wakeLock.release();
//        }
//        super.onDestroy();
//    }
//
//    private void becomeForeground() {
//        BubbleNotifier.ensureChannels(this);
//        Notification notification = ongoingNotification();
//        if (Build.VERSION.SDK_INT >= 34) {
//            startForeground(ONGOING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
//        } else {
//            startForeground(ONGOING_ID, notification);
//        }
//    }
//
//    private Notification ongoingNotification() {
//        Intent stop = new Intent(this, BubbleService.class).setAction(ACTION_STOP);
//        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
//        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
//            flags |= PendingIntent.FLAG_IMMUTABLE;
//        }
//        PendingIntent stopIntent = PendingIntent.getService(this, 1, stop, flags);
//        Notification.Action stopAction = new Notification.Action.Builder(
//                Icon.createWithResource(this, R.drawable.ic_bubble), "停止", stopIntent).build();
//        return new Notification.Builder(this, BubbleNotifier.ONGOING_CHANNEL_ID)
//                .setSmallIcon(R.drawable.ic_bubble)
//                .setContentTitle("Bubble")
//                .setContentText("每 5 秒显示")
//                .setOngoing(true)
//                .setCategory(Notification.CATEGORY_SERVICE)
//                .setOnlyAlertOnce(true)
//                .addAction(stopAction)
//                .build();
//    }
//
//    private void acquireWakeLock() {
//        if (wakeLock != null) {
//            return;
//        }
//        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
//        if (power == null) {
//            return;
//        }
//        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ghost:bubble");
//        wakeLock.setReferenceCounted(false);
//        wakeLock.acquire();
//    }
//
//    private void log(String message) {
//        Log.i(BubbleNotifier.TAG, "[bubble] " + message);
//        main.post(() -> {
//            App app = App.instance();
//            if (app != null && app.getAppLog() != null) {
//                app.getAppLog().message("bubble", message);
//            }
//        });
//    }
//}
