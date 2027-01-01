package app.morphe.extension.newx.scrollbreak;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.Nullable;

import app.morphe.extension.crimera.settings.CustomScreenFragment;
import app.morphe.extension.crimera.settings.SettingsUi;
import app.morphe.extension.crimera.ui.ChoiceRow;
import app.morphe.extension.crimera.ui.DialogView;
import app.morphe.extension.newx.settings.NewXSettingsActivity;
import app.morphe.extension.newx.ui.Theme;
import app.morphe.extension.shared.StringRef;

/** Scroll break screen: when a break starts, and a slider for how long it lasts. */
@SuppressWarnings("deprecation")
public final class ScrollBreakFragment extends CustomScreenFragment {
    private static final float DISABLED_ALPHA = 0.4f;

    private TextView limitValue;
    private View lengthSection;
    private TextView lengthValue;
    private SeekBar lengthSlider;

    @Override
    public View onCreateView(
            LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        Context context = getActivity();

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(SettingsUi.backgroundColor(context));

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, Theme.dpToPx(context, 8f), 0, Theme.dpToPx(context, 32f));
        scroll.addView(content, new ViewGroup.LayoutParams(-1, -2));

        content.addView(limitSection(context), new LinearLayout.LayoutParams(-1, -2));
        lengthSection = lengthSection(context);
        content.addView(lengthSection, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout hint = section(context);
        TextView hintText = SettingsUi.summaryText(context);
        hintText.setText(StringRef.str("piko_newx_scroll_break_hint"));
        hint.addView(hintText, new LinearLayout.LayoutParams(-1, -2));
        content.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        refresh();
        return scroll;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() instanceof NewXSettingsActivity settingsActivity) {
            settingsActivity.setPageTitle(StringRef.str("piko_newx_scroll_break_title"));
        }
    }

    private View limitSection(Context context) {
        LinearLayout section = section(context);
        SettingsUi.applyRippleBackground(section);
        section.setOnClickListener(ignored -> showLimits());

        TextView title = SettingsUi.titleText(context);
        title.setText(StringRef.str("piko_newx_scroll_break_after_title"));
        section.addView(title, new LinearLayout.LayoutParams(-1, -2));

        limitValue = SettingsUi.summaryText(context);
        section.addView(limitValue, new LinearLayout.LayoutParams(-1, -2));
        return section;
    }

    private View lengthSection(Context context) {
        LinearLayout section = section(context);

        LinearLayout heading = new LinearLayout(context);
        heading.setOrientation(LinearLayout.HORIZONTAL);
        TextView title = SettingsUi.titleText(context);
        title.setText(StringRef.str("piko_newx_scroll_break_length_title"));
        heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        lengthValue = SettingsUi.titleText(context);
        lengthValue.setTextColor(Theme.primaryAccent(context));
        heading.addView(lengthValue, new LinearLayout.LayoutParams(-2, -2));
        section.addView(heading, new LinearLayout.LayoutParams(-1, -2));

        TextView summary = SettingsUi.summaryText(context);
        summary.setText(StringRef.str("piko_newx_scroll_break_length_summary"));
        section.addView(summary, new LinearLayout.LayoutParams(-1, -2));

        lengthSlider = new SeekBar(context);
        lengthSlider.setMax(steps(ScrollBreakSettings.MAX_LENGTH_MINUTES));
        lengthSlider.setMinimumHeight(Theme.dpToPx(context, 48f));
        ColorStateList accent = ColorStateList.valueOf(Theme.primaryAccent(context));
        lengthSlider.setProgressTintList(accent);
        lengthSlider.setThumbTintList(accent);
        lengthSlider.setProgress(steps(ScrollBreakSettings.lengthMinutes()));
        lengthSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar slider, int progress, boolean fromUser) {
                showLength(progress);
                if (fromUser) ScrollBreakSettings.saveLength(minutes(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar slider) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar slider) {
            }
        });
        LinearLayout.LayoutParams sliderParams = new LinearLayout.LayoutParams(-1, -2);
        sliderParams.topMargin = Theme.dpToPx(context, 8f);
        section.addView(lengthSlider, sliderParams);
        showLength(lengthSlider.getProgress());
        return section;
    }

    private void showLength(int progress) {
        String title = StringRef.str("piko_newx_scroll_break_length_title");
        String value = StringRef.str("piko_newx_scroll_break_length_minutes", minutes(progress));
        lengthValue.setText(value);
        lengthSlider.setContentDescription(title + ", " + value);
    }

    private void showLimits() {
        Activity activity = getActivity();
        if (activity == null) return;

        LinearLayout options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL);
        DialogView dialog = new DialogView(activity)
                .setTitle(StringRef.str("piko_newx_scroll_break_after_title"))
                .setSubtitle(StringRef.str("piko_newx_scroll_break_after_summary"))
                .setScrollableBodyView(options);
        dialog.getDialog().setCanceledOnTouchOutside(true);

        int current = ScrollBreakSettings.limitMinutes();
        for (int minutes : ScrollBreakSettings.limits()) {
            ChoiceRow row = SettingsUi.choiceRow(activity, limitText(minutes), minutes == current, false);
            row.setOnCheckedChangeListener(ignored -> {
                ScrollBreakSettings.saveLimit(minutes);
                dialog.dismiss();
                refresh();
            });
            options.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        dialog.show();
    }

    /** The length only matters once breaks are on. */
    private void refresh() {
        int limit = ScrollBreakSettings.limitMinutes();
        boolean on = limit != ScrollBreakSettings.OFF;
        limitValue.setText(limitText(limit));
        lengthSlider.setEnabled(on);
        lengthSection.setAlpha(on ? 1f : DISABLED_ALPHA);
    }

    private static String limitText(int minutes) {
        return minutes == ScrollBreakSettings.OFF
                ? StringRef.str("piko_newx_scroll_break_after_off")
                : StringRef.str("piko_newx_scroll_break_after_minutes", minutes);
    }

    private static int steps(int minutes) {
        return (minutes - ScrollBreakSettings.MIN_LENGTH_MINUTES) / ScrollBreakSettings.LENGTH_STEP_MINUTES;
    }

    private static int minutes(int steps) {
        return ScrollBreakSettings.MIN_LENGTH_MINUTES + steps * ScrollBreakSettings.LENGTH_STEP_MINUTES;
    }

    private static LinearLayout section(Context context) {
        LinearLayout section = new LinearLayout(context);
        section.setOrientation(LinearLayout.VERTICAL);
        int side = Theme.dpToPx(context, 24f);
        int vertical = Theme.dpToPx(context, 14f);
        section.setPadding(side, vertical, side, vertical);
        return section;
    }
}
