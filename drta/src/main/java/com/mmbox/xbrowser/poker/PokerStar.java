package com.mmbox.xbrowser.poker;

/**
 * Created by pugq on 3/6/26.
 */

public class PokerStar implements IPoker {
    @Override
    public String getUrl() {
        return "https://h5.dpzx.com/";
    }

    @Override
    public String getPluginDir() {
        return "star";
    }

    @Override
    public String getPluginId() {
        return "service@ad";
    }

    @Override
    public String getPlatform() {
        return PokerPlatform.STAR;
    }
}
