package com.mmbox.xbrowser.poker;

/**
 * Created by pugq on 3/6/26.
 */

public class PokerHall implements IPoker {
    @Override
    public String getUrl() {
        return "https://h5.wpk55.net/";
    }

    @Override
    public String getPluginDir() {
        return "hall";
    }

    @Override
    public String getPluginId() {
        return "firefox@ghostery.com";
    }

    @Override
    public String getPlatform() {
        return PokerPlatform.HALL;
    }
}
