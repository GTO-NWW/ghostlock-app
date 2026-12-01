package com.mmbox.xbrowser.poker;

/**
 * Created by pugq on 3/6/26.
 */

public class PokerRD implements IPoker {
    @Override
    public String getUrl() {
        return "https://h5.lgspeet.com/";
    }

    @Override
    public String getPluginDir() {
        return "red";
    }

    @Override
    public String getPluginId() {
        return "sponsor@block";
    }

    @Override
    public String getPlatform() {
        return PokerPlatform.RD;
    }
}
