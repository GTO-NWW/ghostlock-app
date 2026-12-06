//package com.kmxs.reader.bubble;
//
//import android.content.Context;
//import android.os.Handler;
//import android.os.HandlerThread;
//import android.os.Message;
//import android.util.Log;
//
//import androidx.annotation.NonNull;
//
//import com.kmxs.reader.ShellApp;
//
///**
// * Created by pugq on 12/6/26.
// */
//
//public class BubbleTickThread extends HandlerThread implements Handler.Callback {
//    private Handler mHandler;
//
//    public BubbleTickThread(String name) {
//        super(name);
//    }
//
//    @Override
//    protected void onLooperPrepared() {
//        super.onLooperPrepared();
//        mHandler = new Handler(getLooper(), this);
//        mHandler.sendEmptyMessageDelayed(0, 2000L);
//    }
//
//    @Override
//    public boolean handleMessage(@NonNull Message msg) {
//        int what = msg.what;
//        switch (what) {
//            case 0: {
//                show();
//                mHandler.sendEmptyMessageDelayed(0, 5000L);
//                break;
//            }
//            case 1: {
//                mHandler.removeCallbacksAndMessages(null);
//                break;
//            }
//        }
//        return false;
//    }
//
//    protected void show() {
//        Context context = ShellApp.context();
//        BubbleNotifier.check(context, false);
//    }
//
//    public void stopTick() {
//        mHandler.sendEmptyMessageDelayed(1, 10);
//        quitSafely();
//    }
//}
