package com.kmxs.reader.bubble;

import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.kmxs.reader.R;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class BubbleActivity extends AppCompatActivity implements BubbleNotifier.TextListener {

    private static final int RECENT_COUNT = 5;

    private TextView textView;
//    private final BubbleNotifier.TextListener textListener = this::render;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bubble);
        textView = findViewById(R.id.bubble_text);
        render();
        BubbleNotifier.addListener(this);
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        render();
    }

    @Override
    protected void onDestroy() {
        BubbleNotifier.removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onRefresh() {
        render();
    }

    private void render() {
        if (textView == null) {
            return;
        }
        List<BubbleMessage> recent = BubbleNotifier.recentMessages();
        String shown = formatRecent(recent);
        textView.post(() -> textView.setText(shown));
    }

    private static String formatRecent(List<BubbleMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return "";
        }
        SimpleDateFormat format = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        int start = Math.max(0, messages.size() - RECENT_COUNT);
        StringBuilder builder = new StringBuilder();
        for (int i = start; i < messages.size(); i++) {
            BubbleMessage item = messages.get(i);
            if (builder.length() > 0) {
                builder.append('\n');
            }
            long time = item != null && item.time > 0L ? item.time : System.currentTimeMillis();
            builder.append(format.format(new Date(time)));
            builder.append(' ');
            if (item != null && item.title != null) {
                builder.append(item.title);
            }
        }
        return builder.toString();
    }


}
