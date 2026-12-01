package com.kmxs.reader.ball;//package com.yhpl.ghost.ball;
//
//import android.app.Activity;
//import android.content.Context;
//import android.graphics.drawable.Drawable;
//
//import com.huxq17.floatball.libarary.FloatBallManager;
//import com.huxq17.floatball.libarary.floatball.FloatBallCfg;
//import com.huxq17.floatball.libarary.menu.FloatMenuCfg;
//import com.huxq17.floatball.libarary.menu.MenuItem;
//import com.huxq17.floatball.libarary.utils.BackGroudSeletor;
//import com.huxq17.floatball.libarary.utils.DensityUtil;
//import com.yhpl.ghost.ball.permission.FloatPermissionManager;
//
///**
// * Created by pugq on 1/27/26.
// */
//
//public class BallManager {
//
//    private static BallManager _instance;
//    private Context context;
//    private FloatBallManager mFloatballManager;
//
//    public static BallManager instance() {
//        if (_instance == null) {
//            synchronized (BallManager.class) {
//                if (_instance == null) {
//                    _instance = new BallManager();
//                }
//            }
//        }
//        return _instance;
//    }
//
//    public void setup(Context context) {
//        this.context = context;
//        int ballSize = DensityUtil.dip2px(context, 45);
//        Drawable ballIcon = BackGroudSeletor.getdrawble("ic_floatball", context);
//        FloatBallCfg ballCfg = new FloatBallCfg(ballSize, ballIcon);
//        //设置悬浮球的位置
//        //FloatBallCfg ballCfg = new FloatBallCfg(ballSize, ballIcon,FloatBallCfg.Gravity.LEFT_CENTER);
//        //设置悬浮球不半隐藏
//        ballCfg.setHideHalfLater(false);
//
//        int menuSize = DensityUtil.dip2px(context, 180);
//        int menuItemSize = DensityUtil.dip2px(context, 40);
//        FloatMenuCfg menuCfg = new FloatMenuCfg(menuSize, menuItemSize);
//        mFloatballManager = new FloatBallManager(context, ballCfg, menuCfg);
//
//        addFloatMenuItem();
//    }
//
//    public void setFloatPermission(Activity activity) {
//        FloatPermissionManager mFloatPermissionManager = new FloatPermissionManager();
//        mFloatballManager.setPermission(new FloatBallManager.IFloatBallPermission() {
//            @Override
//            public boolean onRequestFloatBallPermission() {
//                requestFloatBallPermission(activity);
//                return true;
//            }
//
//            @Override
//            public boolean hasFloatBallPermission(Context context) {
//                return mFloatPermissionManager.checkPermission(context);
//            }
//
//            @Override
//            public void requestFloatBallPermission(Activity activity) {
//                mFloatPermissionManager.applyPermission(activity);
//            }
//
//        });
//        mFloatballManager.show();
////        boolean hasPermission = mFloatPermissionManager.checkPermission(activity);
////        if (hasPermission){
////            return;
////        }
////        mFloatPermissionManager.applyOrShowFloatWindow(activity);
//
//    }
//
//    private int y = 200;
//
//    private void addFloatMenuItem() {
//        MenuItem personItem = new MenuItem(BackGroudSeletor.getdrawble("ic_chip", this.context)) {
//            @Override
//            public void action() {
//                mFloatballManager.closeMenu();
//            }
//        };
//        MenuItem walletItem = new MenuItem(BackGroudSeletor.getdrawble("ic_poker", this.context)) {
//            @Override
//            public void action() {
//                mFloatballManager.closeMenu();
////                RouterUtil.Companion.startPokerH5(PokerPlatform.WE);
//            }
//        };
//        MenuItem settingItem = new MenuItem(BackGroudSeletor.getdrawble("ic_setting", this.context)) {
//            @Override
//            public void action() {
//                mFloatballManager.closeMenu();
//            }
//        };
//        mFloatballManager.addMenuItem(personItem)
//                .addMenuItem(walletItem)
//                .addMenuItem(settingItem)
//                .buildMenu();
//    }
//
//    public void showText(String text) {
//        mFloatballManager.setLabel(text);
//    }
//
//
//}
