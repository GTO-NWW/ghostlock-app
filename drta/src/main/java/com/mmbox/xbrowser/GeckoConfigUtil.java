package com.mmbox.xbrowser;

import android.content.Context;
import android.util.Log;

import com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Created by pugq on 2/26/26.
 */

class GeckoConfigUtil {
    public static String getGeckoConfigPath(Context context) {
        String fileName = "geckoview-config.yaml";
        File outFile = new File(context.getFilesDir(), fileName);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (InputStream in = context.getAssets().open(fileName);
             OutputStream out = new FileOutputStream(outFile)) {

            byte[] buffer = new byte[1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                bos.write(buffer, 0, read);
            }
            byte[] bytes = bos.toByteArray();
            String config = new String(bytes);
            config = config.replace("general.useragent.override: \"\"", "general.useragent.override: \"" + PilotApiBaseUrlStore.INSTANCE.getUserAgent() + "\"");
            out.write(config.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            return null;
        }

        return outFile.getAbsolutePath();
    }
}
