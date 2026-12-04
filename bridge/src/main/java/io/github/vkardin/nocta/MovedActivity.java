package io.github.vkardin.nocta;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The old app now only explains where it went and passes the settings on. */
public class MovedActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(0xFF0B0B10);
        l.setPadding((int) (28 * dp), 0, (int) (28 * dp), 0);
        TextView t = new TextView(this);
        t.setText(R.string.title);
        t.setTextSize(26);
        t.setTextColor(0xFFF2F0F5);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        TextView s = new TextView(this);
        s.setText(R.string.text);
        s.setTextSize(15);
        s.setTextColor(0xFF9C99A6);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, (int) (14 * dp), 0, (int) (26 * dp));
        l.addView(s);
        l.addView(button(getString(R.string.open), 0xFFFF9E7A, 0xFF14111F, () -> {
            Intent i = getPackageManager().getLaunchIntentForPackage("io.github.vkardin.klokko");
            if (i != null) startActivity(i);
        }, dp));
        l.addView(button(getString(R.string.remove), 0xFF1E1E27, 0xFFF2F0F5, () ->
                startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName()))), dp));
        setContentView(l);
    }

    private TextView button(String text, int bg, int fg, Runnable r, float dp) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(16);
        b.setTextColor(fg);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, (int) (14 * dp), 0, (int) (14 * dp));
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(26 * dp);
        b.setBackground(d);
        b.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = (int) (10 * dp);
        b.setLayoutParams(p);
        return b;
    }
}
