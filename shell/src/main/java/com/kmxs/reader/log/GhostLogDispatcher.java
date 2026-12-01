package com.kmxs.reader.log;

import android.util.Log;

/**
 * Created by pugq on 9/25/26.
 */

public class GhostLogDispatcher implements GhostLog {

    private GhostLog extraLog;
    private GhostLog fileLog;

    @Override
    public void message(String tag, String message) {
        Log.e(tag, message);
        if (fileLog != null) {
            fileLog.message(tag, message);
        }
        if (extraLog == null) {
            return;
        }
        extraLog.message(tag, message);
    }

    @Override
    public void error(String message) {
        if (fileLog != null) {
            fileLog.error(message);
        }
        if (extraLog == null) {
            return;
        }
        extraLog.error(message);
    }

    public void setExtraLog(GhostLog extraLog) {
        this.extraLog = extraLog;
    }

    public void setFileLog(GhostLog fileLog) {
        this.fileLog = fileLog;
    }
}
