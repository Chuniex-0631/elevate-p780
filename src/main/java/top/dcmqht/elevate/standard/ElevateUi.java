package top.dcmqht.elevate.standard;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared dimensions, typography and interactive states for the device, storage and apps pages. */
final class ElevateUi {
    static final int C_BG = 0xff0b0e13, C_CARD = 0xff161c24, C_CARD2 = 0xff232c38;
    static final int C_TEXT = 0xfff0f3f6, C_DIM = 0xffb0bdcd, C_ACCENT = 0xff63dfcc;
    static final int C_WARN = 0xffffb3ac;
    static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    private final Context context;

    ElevateUi(Context context) {
        this.context = context;
    }

    int dp(float value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }

    TextView text(String value, int color, int size, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(null, Typeface.BOLD);
        return view;
    }

    TextView heading(String value) {
        TextView view = text(value, C_TEXT, 22, true);
        view.setAccessibilityHeading(true);
        return view;
    }

    GradientDrawable surface(int color, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }

    Drawable control(int color) {
        StateListDrawable states = new StateListDrawable();
        GradientDrawable focused = surface(color, 12);
        focused.setStroke(dp(2), C_ACCENT);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, surface(color, 12));
        return new RippleDrawable(ColorStateList.valueOf(0x4470ebd9), states, null);
    }

    LinearLayout card() {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setBackground(surface(C_CARD, 16));
        view.setPadding(dp(16), dp(12), dp(16), dp(12));
        return view;
    }

    Button button(String label) {
        Button view = new Button(context);
        view.setText(label);
        view.setAllCaps(false);
        view.setTextSize(14);
        view.setTextColor(new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{C_DIM, C_TEXT}));
        view.setGravity(Gravity.CENTER);
        view.setMinWidth(dp(48));
        view.setMinimumWidth(dp(48));
        view.setMinHeight(dp(48));
        view.setMinimumHeight(dp(48));
        view.setPadding(dp(12), dp(6), dp(12), dp(6));
        view.setBackground(control(C_CARD2));
        return view;
    }

    AlertDialog show(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new InsetDrawable(surface(C_CARD, 16), dp(8)));
        }
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE,
                AlertDialog.BUTTON_NEUTRAL}) {
            Button button = dialog.getButton(which);
            if (button != null) button.setTextColor(C_ACCENT);
        }
        return dialog;
    }

    void markTab(TextView tab, boolean selected) {
        tab.setSelected(selected);
        tab.setTextColor(selected ? C_ACCENT : C_DIM);
        tab.setTypeface(null, selected ? Typeface.BOLD : Typeface.NORMAL);
        tab.setBackground(control(selected ? C_CARD2 : C_CARD));
    }

    static void decorative(View view) {
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
}
