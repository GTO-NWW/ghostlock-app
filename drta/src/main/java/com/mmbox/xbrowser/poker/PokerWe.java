package com.mmbox.xbrowser.poker;

/**
 * Created by pugq on 3/6/26.
 */

public class PokerWe implements IPoker {
    @Override
    public String getUrl() {
        return "https://h5.wpk68.net/";
    }

    @Override
    public String getPluginDir() {
        return "plug";
    }

    @Override
    public String getPluginId() {
        return "plug@id";
    }

    @Override
    public String getPlatform() {
        return PokerPlatform.WE;
    }
}
