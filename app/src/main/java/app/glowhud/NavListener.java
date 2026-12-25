package app.glowhud;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Reads the turn-by-turn notification that Google Maps (or Waze) shows while it navigates. */
public final class NavListener extends NotificationListenerService {
    static final String MAPS = "com.google.android.apps.maps", WAZE = "com.waze";
    /** The latest instruction, or null when no app is navigating. */
    static volatile Nav nav;
    /** What the notification said, word for word, for the check on the start screen. */
    static volatile String raw;
    static volatile boolean connected;
    private static String key;

    @Override public void onListenerConnected() {
        connected = true;
        StatusBarNotification[] all = null;
        try { all = getActiveNotifications(); } catch (RuntimeException ignored) { }
        if (all != null) for (StatusBarNotification s : all) onNotificationPosted(s);
    }

    @Override public void onListenerDisconnected() {
        connected = false;
        nav = null;
        requestRebind(new ComponentName(this, NavListener.class));
    }

    @Override public void onNotificationRemoved(StatusBarNotification s) {
        if (s.getKey().equals(key)) {
            nav = null;
            key = null;
            Engine.mapsEnded();
            offer(false);
        }
    }

    @Override public void onNotificationPosted(StatusBarNotification s) {
        boolean waze = WAZE.equals(s.getPackageName());
        boolean test = BuildConfig.DEBUG && "app.glowhud.fakemaps".equals(s.getPackageName());
        if (!waze && !test && !MAPS.equals(s.getPackageName())) return;
        Notification n = s.getNotification();
        if (!s.isOngoing() && !Notification.CATEGORY_NAVIGATION.equals(n.category)) return;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;

        List<String> t = new ArrayList<>();
        Bundle e = n.extras;
        for (String k : new String[]{Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT,
                Notification.EXTRA_BIG_TEXT, Notification.EXTRA_INFO_TEXT, Notification.EXTRA_SUMMARY_TEXT}) {
            CharSequence c = e.getCharSequence(k);
            if (c != null && c.length() > 0) t.add(c.toString());
        }
        Icon large = n.getLargeIcon();
        Drawable arrow = null;
        try { if (large != null) arrow = large.loadDrawable(this); } catch (RuntimeException ignored) { }

        MapsParser p = MapsParser.parse(t.toArray(new String[0]));
        if (!p.valid()) {   // older Maps versions draw their own notification layout
            Drawable[] pic = {null};
            RemoteViews v = n.bigContentView != null ? n.bigContentView : n.contentView;
            if (v != null) try {
                walk(v.apply(this, null), t, pic);
                p = MapsParser.parse(t.toArray(new String[0]));
                if (arrow == null) arrow = pic[0];
            } catch (RuntimeException ignored) { }
        }
        raw = String.join("\n", t);
        if (!p.valid()) {
            // "Rerouting" and the like: keep the trip on screen but drop the old turn.
            if (s.getKey().equals(key) && !t.isEmpty()) { Nav x = new Nav(); x.source = Nav.MAPS; x.road = t.get(0); x.at = SystemClock.elapsedRealtime(); nav = x; }
            return;
        }
        Nav x = new Nav();
        x.source = waze ? Nav.WAZE : Nav.MAPS;
        x.dist = p.dist; x.metres = p.metres; x.road = p.road;
        x.eta = p.eta; x.remain = p.remain; x.duration = p.duration;
        x.turn = p.turn;
        if (arrow != null) {
            Bitmap b = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888);
            arrow.setBounds(0, 0, 144, 144);
            arrow.draw(new Canvas(b));
            int[] px = new int[144 * 144];
            b.getPixels(px, 0, 144, 0, 0, 144, 144);
            int solid = 0;
            for (int c : px) if ((c >>> 24) > 128) solid++;
            int seen = ArrowReader.read(px, 144, 144);
            if (x.turn == Turn.NONE) x.turn = seen;
            // A picture that fills its square would show as a block once tinted, so the drawn arrow is used instead.
            if (solid > 0 && solid < px.length * 0.6) x.icon = b;
        }
        x.at = SystemClock.elapsedRealtime();
        boolean fresh = nav == null;
        nav = x;
        key = s.getKey();
        if (fresh) offer(true);
    }

    private void walk(View v, List<String> t, Drawable[] pic) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView && ((TextView) v).getText().length() > 0) t.add(((TextView) v).getText().toString());
        if (v instanceof ImageView && ((ImageView) v).getDrawable() != null) {
            Drawable d = ((ImageView) v).getDrawable();
            if (pic[0] == null || d.getIntrinsicWidth() > pic[0].getIntrinsicWidth()) pic[0] = d;
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) walk(((ViewGroup) v).getChildAt(i), t, pic);
    }

    /** One tap from Google Maps to the HUD: a notification that appears when Maps starts to navigate. */
    private void offer(boolean show) {
        NotificationManager m = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (!show || HudActivity.showing) { m.cancel(1); return; }
        m.createNotificationChannel(new NotificationChannel("offer", "Open the HUD", NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, HudActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        m.notify(1, new Notification.Builder(this, "offer").setSmallIcon(R.drawable.ic_small)
                .setContentTitle("Navigation started").setContentText("Tap to show it on the windshield")
                .setContentIntent(open).setAutoCancel(true).setTimeoutAfter(60000).build());
    }
}
