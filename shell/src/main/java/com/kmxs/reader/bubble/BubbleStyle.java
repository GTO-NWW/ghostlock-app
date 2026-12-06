package com.kmxs.reader.bubble;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;

import androidx.core.app.Person;
import androidx.core.content.LocusIdCompat;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.graphics.drawable.IconCompat;

import com.kmxs.reader.R;

/**
 * Created by pugq on 9/26/26.
 */

class BubbleStyle {

    public static Person getPerson(BubbleMessage message) {
        String name = null;
        if (message != null) {
            name = message.partner;
        }
        if (TextUtils.isEmpty(name)) {
            name = "Default";
        }
        Person.Builder partnerBuilder = new Person.Builder()
                .setName(name)
                .setKey("notify")
                .setImportant(true);
        return partnerBuilder.build();
    }

    public static String partnerFor(int action) {

        switch (action) {
            case 0: {
                return "Bet";
            }
            case 1: {
                return "Call";
            }
            case 2: {
                return "Check";
            }
            case 3: {
                return "Fold";
            }
            case 4: {
                return "AllIn";
            }
            case 5: {
                return "App";
            }
            default: {
                return "Other";
            }

        }
    }

    static int drawableFor(int action) {
//        switch (action) {
//            case 0:
//                return R.drawable.person_bet;
//            case 1:
//                return R.drawable.person_call;
//            case 2:
//                return R.drawable.person_check;
//            case 3:
//                return R.drawable.person_fold;
//            case 4:
//                return R.drawable.person_allin;
//            case 5:
//                return R.drawable.person_app;
//            default:
//                return R.drawable.person_other;
//        }
        switch (action) {
            case 0:
            case 1:
                return R.drawable.tip_yellow;
            case 2:
                return R.drawable.tip_green;
            case 3:
            case 4:
                return R.drawable.tip_red;
            case 5:
            default:
                return R.drawable.tip_app;
        }
    }

    static String labelFor(int action) {
        switch (action) {
            case 0:
                return "下注";
            case 1:
                return "跟注";
            case 2:
                return "过牌";
            case 3:
                return "弃牌";
            case 4:
                return "全下";
            case 5:
                return "APP";
            default:
                return "其他";
        }
    }

    public static int typeForMethod(String method) {
        if (method == null) {
            return 5;
        }
        switch (method) {
            case "betBox":
            case "raiseBox":
            case "slideBox":
                return 0;
            case "callBox":
                return 1;
            case "checkBox":
                return 2;
            case "foldBox":
                return 3;
            case "allinBox":
                return 4;
            case "app":
                return 5;
            default:
                return 6;
        }
    }

    public static ShortcutInfoCompat shortcutInfo(Context context, Person partner, int action) {
        ShortcutInfoCompat.Builder shortcutBuilder = new ShortcutInfoCompat.Builder(context, BubbleNotifier.SHORTCUT_ID)
                .setLongLived(true)
                .setShortLabel("Bubble")
                .setLongLabel("Bubble")
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_launcher_foreground))
                .setIntent(new Intent(context, BubbleActivity.class).setAction(Intent.ACTION_VIEW))
                .setPerson(partner)
                .setLocusId(new LocusIdCompat(BubbleNotifier.SHORTCUT_ID));

        switch (action) {
            case 0: {
                shortcutBuilder.setIcon(IconCompat.createWithResource(context, R.drawable.person_bet));
                shortcutBuilder.setShortLabel("Bet");
                shortcutBuilder.setLongLabel("BetLong");
                break;
            }
            case 1: {
                shortcutBuilder.setIcon(IconCompat.createWithResource(context, R.drawable.person_call));
                shortcutBuilder.setShortLabel("Call");
                shortcutBuilder.setLongLabel("CallLong");
                break;
            }
            case 2: {
                shortcutBuilder.setIcon(IconCompat.createWithResource(context, R.drawable.person_check));
                shortcutBuilder.setShortLabel("Check");
                shortcutBuilder.setLongLabel("CheckLong");
                break;
            }
            case 3: {
                shortcutBuilder.setIcon(IconCompat.createWithResource(context, R.drawable.person_fold));
                shortcutBuilder.setShortLabel("Fold");
                shortcutBuilder.setLongLabel("FoldLong");
                break;
            }
            case 4: {
                shortcutBuilder.setIcon(IconCompat.createWithResource(context, R.drawable.person_allin));
                shortcutBuilder.setShortLabel("AllIn");
                shortcutBuilder.setLongLabel("AllInLong");
                break;
            }
            default: {
                shortcutBuilder.setIcon(IconCompat.createWithResource(context, R.drawable.person_other));
                shortcutBuilder.setShortLabel("Other");
                shortcutBuilder.setLongLabel("OtherLong");
                break;
            }

        }
        ShortcutInfoCompat shortcut = shortcutBuilder.build();
        return shortcut;
    }


}
