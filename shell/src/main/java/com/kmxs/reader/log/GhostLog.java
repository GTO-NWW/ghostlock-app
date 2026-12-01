package com.kmxs.reader.log;

/**
 * Created by pugq on 9/25/26.
 */

public interface GhostLog {

    void message(String tag, String message);

    void error(String message);

}
