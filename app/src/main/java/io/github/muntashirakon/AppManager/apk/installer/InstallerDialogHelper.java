// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.installer;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.LinearLayoutCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentContainerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textview.MaterialTextView;

import java.util.Collections;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.dialog.DialogTitleBuilder;

public final class InstallerDialogHelper {
    public interface OnClickButtonsListener {
        void triggerInstall();

        void triggerCancel();
    }

    private final Context mContext;
    private final InstallerDialogFragment mFragment;
    private final DialogTitleBuilder mTitleBuilder;
    private final FragmentContainerView mFragmentContainer;
    private final MaterialTextView mMessage;
    private final LinearLayoutCompat mLayout;
    private final int mFragmentId = R.id.fragment_container_view_tag;
    private final AlertDialog mDialog;
    private final Button mPositiveBtn;
    private final Button mNegativeBtn;
    private final Button mNeutralBtn;

    /**
     * Lets Back do what the dialog's Cancel or Close button does while that button shows. The installer's dialogs
     * aren't cancelable, so an outside tap can't drop an install, but that left Back doing nothing at all. While an
     * install runs the button is hidden, and Back still does nothing.
     */
    @NonNull
    public static <T extends AlertDialog> T pressNegativeOnBack(@NonNull T dialog) {
        dialog.getOnBackPressedDispatcher().addCallback(new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
                if (negative != null && negative.getVisibility() == View.VISIBLE && negative.isEnabled()) {
                    negative.performClick();
                }
            }
        });
        return dialog;
    }

    public InstallerDialogHelper(@NonNull InstallerDialogFragment fragment, @NonNull AlertDialog dialog) {
        mContext = fragment.requireContext();
        mFragment = fragment;
        mDialog = dialog;
        View view = mFragment.getDialogView();
        mTitleBuilder = mFragment.getTitleBuilder();
        mFragmentContainer = view.findViewById(mFragmentId);
        mMessage = view.findViewById(R.id.message);
        mLayout = view.findViewById(R.id.layout);
        mPositiveBtn = mDialog.getButton(AlertDialog.BUTTON_POSITIVE);
        mNegativeBtn = mDialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        mNeutralBtn = mDialog.getButton(AlertDialog.BUTTON_NEUTRAL);
    }

    public void initProgress(@NonNull View.OnClickListener cancelListener) {
        // Title section
        mTitleBuilder.setTitle(R.string._undefined)
                .setStartIcon(R.drawable.ic_get_app)
                .setSubtitle(null)
                .setEndIcon(null, null);
        showProgress(cancelListener);
    }

    /**
     * Shows the progress body under the title already there, so a check that runs after the
     * package loaded keeps the app's name and icon (#118).
     */
    public void showProgress(@NonNull View.OnClickListener cancelListener) {
        // Options can't change while this runs
        mTitleBuilder.setEndIcon(null, null);
        // Buttons
        mPositiveBtn.setVisibility(View.GONE);
        mNeutralBtn.setVisibility(View.GONE);
        mNegativeBtn.setVisibility(View.VISIBLE);
        mNegativeBtn.setText(R.string.cancel);
        mNegativeBtn.setOnClickListener(cancelListener);
        // Body
        View v = View.inflate(mContext, R.layout.dialog_progress2, null);
        TextView tv = v.findViewById(android.R.id.text1);
        tv.setText(R.string.staging_apk_files);
        mLayout.setVisibility(View.VISIBLE);
        mLayout.removeAllViews();
        mLayout.addView(v);
        mMessage.setVisibility(View.GONE);
        mFragmentContainer.setVisibility(View.GONE);
    }

    /**
     * @param name   what failed to open, usually its file name; the installer's name when unknown
     * @param reason what's wrong with it, shown under the general failure line
     */
    public void showParseFailedDialog(@Nullable CharSequence name, @Nullable CharSequence reason,
                                      @NonNull View.OnClickListener closeListener) {
        // Title section: never "Undefined" (#119)
        mTitleBuilder.setTitle(!TextUtils.isEmpty(name) ? name : mContext.getString(R.string.package_installer))
                .setStartIcon(R.drawable.ic_get_app)
                .setSubtitle(null)
                .setEndIcon(null, null);
        // Buttons
        mPositiveBtn.setVisibility(View.GONE);
        mNeutralBtn.setVisibility(View.GONE);
        mNegativeBtn.setVisibility(View.VISIBLE);
        mNegativeBtn.setText(R.string.close);
        mNegativeBtn.setOnClickListener(closeListener);
        // Body
        mLayout.setVisibility(View.GONE);
        mMessage.setVisibility(View.VISIBLE);
        CharSequence failed = mContext.getString(R.string.failed_to_fetch_package_info);
        mMessage.setText(TextUtils.isEmpty(reason) ? failed : failed + "\n\n" + reason);
        mFragmentContainer.setVisibility(View.GONE);
    }

    public void setTitle(@NonNull CharSequence title) {
        mTitleBuilder.setTitle(title);
    }

    public void onParseSuccess(@NonNull CharSequence title, @NonNull CharSequence subtitle, @Nullable Drawable icon,
                               @Nullable View.OnClickListener optionsClickListener) {
        mTitleBuilder.setTitle(title)
                .setStartIcon(InstallerIconSanitizer.sanitizeForDialog(mContext, icon))
                .setSubtitle(subtitle);
        if (optionsClickListener != null) {
            mTitleBuilder.setEndIcon(R.drawable.ic_settings, optionsClickListener)
                    .setEndIconContentDescription(R.string.installer_options);
        } else mTitleBuilder.setEndIcon(null, null);
    }

    /**
     * Puts one line under the version line: whether the checksum at the end of the file name
     * matches the file. It says nothing about who made the file.
     */
    public void showFileNameChecksum(@NonNull CharSequence subtitle, boolean matches) {
        SpannableStringBuilder line = new SpannableStringBuilder(subtitle).append('\n');
        int start = line.length();
        line.append(mContext.getString(matches ? R.string.installer_file_name_checksum_matches
                : R.string.installer_file_name_checksum_differs));
        int color = MaterialColors.getColor(mContext, matches ? androidx.appcompat.R.attr.colorPrimary
                : androidx.appcompat.R.attr.colorError, "InstallerDialogHelper");
        line.setSpan(new ForegroundColorSpan(color), start, line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        mTitleBuilder.setSubtitle(line);
    }

    public void showWhatsNewDialog(@StringRes int installButtonRes, @NonNull Fragment fragment,
                                   @NonNull OnClickButtonsListener onClickButtonsListener,
                                   @NonNull View.OnClickListener appInfoButtonListener) {
        // Buttons
        mNeutralBtn.setVisibility(View.VISIBLE);
        mNeutralBtn.setText(R.string.app_info);
        mNeutralBtn.setOnClickListener(appInfoButtonListener);
        mPositiveBtn.setVisibility(View.VISIBLE);
        mPositiveBtn.setText(installButtonRes);
        mPositiveBtn.setOnClickListener(v -> onClickButtonsListener.triggerInstall());
        mNegativeBtn.setVisibility(View.VISIBLE);
        mNegativeBtn.setText(R.string.cancel);
        mNegativeBtn.setOnClickListener(v -> onClickButtonsListener.triggerCancel());
        // Body
        mLayout.setVisibility(View.GONE);
        mMessage.setVisibility(View.GONE);
        mFragmentContainer.setVisibility(View.VISIBLE);
        mFragment.getChildFragmentManager().beginTransaction().replace(mFragmentId, fragment).commit();
    }

    public void showInstallConfirmationDialog(@StringRes int installButtonRes,
                                              @NonNull OnClickButtonsListener onClickButtonsListener,
                                              @NonNull View.OnClickListener appInfoButtonListener) {
        showInstallConfirmationDialog(installButtonRes, onClickButtonsListener, appInfoButtonListener, null);
    }

    /**
     * Confirmation-prompt variant that also surfaces a tracker callout below the
     * stock install message. Lets users see "this APK contains 24 known tracking
     * SDKs" before tapping Install. {@code trackerCallout} is appended verbatim;
     * pass {@code null} for the legacy single-line message.
     */
    public void showInstallConfirmationDialog(@StringRes int installButtonRes,
                                              @NonNull OnClickButtonsListener onClickButtonsListener,
                                              @NonNull View.OnClickListener appInfoButtonListener,
                                              @androidx.annotation.Nullable CharSequence trackerCallout) {
        showInstallConfirmationDialog(installButtonRes, onClickButtonsListener, appInfoButtonListener,
                trackerCallout, Collections.emptyList());
    }

    public void showInstallConfirmationDialog(@StringRes int installButtonRes,
                                              @NonNull OnClickButtonsListener onClickButtonsListener,
                                              @NonNull View.OnClickListener appInfoButtonListener,
                                              @androidx.annotation.Nullable CharSequence trackerCallout,
                                              @NonNull List<CharSequence> privilegeChips) {
        showInstallConfirmationDialog(installButtonRes, R.string.cancel, onClickButtonsListener,
                appInfoButtonListener, trackerCallout, privilegeChips);
    }

    public void showInstallConfirmationDialog(@StringRes int installButtonRes,
                                              @StringRes int cancelButtonRes,
                                              @NonNull OnClickButtonsListener onClickButtonsListener,
                                              @NonNull View.OnClickListener appInfoButtonListener,
                                              @androidx.annotation.Nullable CharSequence trackerCallout,
                                              @NonNull List<CharSequence> privilegeChips) {
        // Buttons
        mNeutralBtn.setVisibility(View.VISIBLE);
        mNeutralBtn.setText(R.string.app_info);
        mNeutralBtn.setOnClickListener(appInfoButtonListener);
        mPositiveBtn.setVisibility(View.VISIBLE);
        mPositiveBtn.setText(installButtonRes);
        mPositiveBtn.setOnClickListener(v -> onClickButtonsListener.triggerInstall());
        mNegativeBtn.setVisibility(View.VISIBLE);
        mNegativeBtn.setText(cancelButtonRes);
        mNegativeBtn.setOnClickListener(v -> onClickButtonsListener.triggerCancel());
        // Body
        mLayout.setVisibility(View.GONE);
        mMessage.setVisibility(View.VISIBLE);
        if (trackerCallout != null && trackerCallout.length() > 0) {
            CharSequence base = mMessage.getResources().getString(R.string.install_app_message);
            mMessage.setText(new StringBuilder(base).append("\n\n").append(trackerCallout));
        } else {
            mMessage.setText(R.string.install_app_message);
        }
        if (!privilegeChips.isEmpty()) {
            CharSequence message = mMessage.getText();
            mMessage.setVisibility(View.GONE);
            mLayout.setVisibility(View.VISIBLE);
            mLayout.removeAllViews();
            MaterialTextView messageView = new MaterialTextView(mContext);
            int hPadding = mContext.getResources().getDimensionPixelSize(R.dimen.premium_space_20);
            int vPadding = mContext.getResources().getDimensionPixelSize(R.dimen.premium_space_16);
            messageView.setPadding(hPadding, vPadding, hPadding, 0);
            messageView.setLineSpacing(mMessage.getLineSpacingExtra(), mMessage.getLineSpacingMultiplier());
            messageView.setTextColor(mMessage.getTextColors());
            messageView.setTextSize(0, mMessage.getTextSize());
            messageView.setText(message);
            mLayout.addView(messageView);
            ChipGroup chipGroup = new ChipGroup(mContext);
            chipGroup.setSingleLine(false);
            chipGroup.setPadding(hPadding, vPadding / 2, hPadding, vPadding);
            for (CharSequence privilegeChip : privilegeChips) {
                Chip chip = (Chip) View.inflate(mContext, R.layout.item_chip, null);
                chip.setText(privilegeChip);
                chip.setCheckable(false);
                chip.setClickable(false);
                chip.setFocusable(false);
                chipGroup.addView(chip);
            }
            mLayout.addView(chipGroup);
        }
        mFragmentContainer.setVisibility(View.GONE);
    }

    public void showApkChooserDialog(@StringRes int installButtonRes, @NonNull Fragment fragment,
                                     @NonNull OnClickButtonsListener onClickButtonsListener,
                                     @NonNull View.OnClickListener appInfoButtonListener) {
        // Buttons
        mNeutralBtn.setVisibility(View.VISIBLE);
        mNeutralBtn.setText(R.string.app_info);
        mNeutralBtn.setOnClickListener(appInfoButtonListener);
        mPositiveBtn.setVisibility(View.VISIBLE);
        mPositiveBtn.setText(installButtonRes);
        mPositiveBtn.setOnClickListener(v -> onClickButtonsListener.triggerInstall());
        mNegativeBtn.setVisibility(View.VISIBLE);
        mNegativeBtn.setText(R.string.cancel);
        mNegativeBtn.setOnClickListener(v -> onClickButtonsListener.triggerCancel());
        // Body
        mLayout.setVisibility(View.GONE);
        mMessage.setVisibility(View.GONE);
        mFragmentContainer.setVisibility(View.VISIBLE);
        mFragment.getChildFragmentManager().beginTransaction().replace(mFragmentId, fragment).commit();
    }

    public void showDowngradeReinstallWarning(@NonNull CharSequence msg,
                                              @NonNull OnClickButtonsListener onClickButtonsListener,
                                              @NonNull View.OnClickListener appInfoButtonListener) {
        // Buttons
        mNeutralBtn.setVisibility(View.VISIBLE);
        mNeutralBtn.setText(R.string.app_info);
        mNeutralBtn.setOnClickListener(appInfoButtonListener);
        mPositiveBtn.setVisibility(View.VISIBLE);
        mPositiveBtn.setText(R.string.yes);
        mPositiveBtn.setOnClickListener(v -> onClickButtonsListener.triggerInstall());
        mNegativeBtn.setVisibility(View.VISIBLE);
        mNegativeBtn.setText(R.string.cancel);
        mNegativeBtn.setOnClickListener(v -> onClickButtonsListener.triggerCancel());
        // Body
        mLayout.setVisibility(View.GONE);
        mMessage.setVisibility(View.VISIBLE);
        mMessage.setText(msg);
        mFragmentContainer.setVisibility(View.GONE);
    }

    public void showSignatureMismatchReinstallWarning(@NonNull CharSequence msg,
                                                      @NonNull OnClickButtonsListener onClickButtonsListener,
                                                      @NonNull View.OnClickListener installOnlyButtonListener,
                                                      boolean isSystem) {
        // Buttons
        mNeutralBtn.setVisibility(View.VISIBLE);
        mNeutralBtn.setText(R.string.only_install);
        mNeutralBtn.setOnClickListener(installOnlyButtonListener);
        mPositiveBtn.setVisibility(isSystem ? View.GONE : View.VISIBLE);
        mPositiveBtn.setText(R.string.yes);
        mPositiveBtn.setOnClickListener(v -> onClickButtonsListener.triggerInstall());
        mNegativeBtn.setVisibility(View.VISIBLE);
        mNegativeBtn.setText(R.string.cancel);
        mNegativeBtn.setOnClickListener(v -> onClickButtonsListener.triggerCancel());
        // Body
        mLayout.setVisibility(View.GONE);
        mMessage.setVisibility(View.VISIBLE);
        mMessage.setText(msg);
        mFragmentContainer.setVisibility(View.GONE);
    }

    public void showInstallProgressDialog(@Nullable View.OnClickListener backgroundButtonListener) {
        // Disable installer options
        mTitleBuilder.setEndIcon(null, null);
        // Buttons
        mNeutralBtn.setVisibility(View.GONE);
        if (backgroundButtonListener != null) {
            mPositiveBtn.setVisibility(View.VISIBLE);
            mPositiveBtn.setText(R.string.background);
            mPositiveBtn.setOnClickListener(backgroundButtonListener);
        } else {
            mPositiveBtn.setVisibility(View.GONE);
        }
        mNegativeBtn.setVisibility(View.GONE);
        // Body
        mLayout.setVisibility(View.VISIBLE);
        View v = View.inflate(mContext, R.layout.dialog_progress2, null);
        TextView tv = v.findViewById(android.R.id.text1);
        tv.setText(R.string.install_in_progress);
        mLayout.removeAllViews();
        mLayout.addView(v);
        mMessage.setVisibility(View.GONE);
        mFragmentContainer.setVisibility(View.GONE);
    }

    public void showInstallFinishedDialog(@NonNull CharSequence msg, @StringRes int cancelOrNextRes,
                                          @NonNull View.OnClickListener cancelClickListener,
                                          @Nullable View.OnClickListener openButtonClickListener,
                                          @Nullable View.OnClickListener neutralButtonClickListener,
                                          @StringRes int neutralButtonLabelRes) {
        // Buttons
        if (neutralButtonClickListener != null && neutralButtonLabelRes != 0) {
            mNeutralBtn.setVisibility(View.VISIBLE);
            mNeutralBtn.setText(neutralButtonLabelRes);
            mNeutralBtn.setOnClickListener(neutralButtonClickListener);
        } else mNeutralBtn.setVisibility(View.GONE);
        if (openButtonClickListener != null) {
            mPositiveBtn.setVisibility(View.VISIBLE);
            mPositiveBtn.setText(R.string.open);
            mPositiveBtn.setOnClickListener(openButtonClickListener);
        } else mPositiveBtn.setVisibility(View.GONE);
        mNegativeBtn.setVisibility(View.VISIBLE);
        mNegativeBtn.setText(cancelOrNextRes);
        mNegativeBtn.setOnClickListener(cancelClickListener);
        // Body
        mLayout.setVisibility(View.GONE);
        mMessage.setVisibility(View.VISIBLE);
        mMessage.setText(msg);
        mFragmentContainer.setVisibility(View.GONE);
    }

    public void dismiss() {
        mDialog.dismiss();
    }
}
