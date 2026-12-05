// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import android.app.AppOpsManager;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;
import java.util.List;

import io.github.muntashirakon.AppManager.R;

/** Issue 31: App Ops mode names come from string resources, so a language file translates them. */
@RunWith(RobolectricTestRunner.class)
public class PackageUtilsAppOpModeTest {
    private static final List<Integer> MODES = Arrays.asList(AppOpsManager.MODE_ALLOWED, AppOpsManager.MODE_IGNORED,
            AppOpsManager.MODE_ERRORED, AppOpsManager.MODE_DEFAULT, AppOpsManager.MODE_FOREGROUND);

    @Test
    public void modeNamesAreTranslatable() {
        Context context = RuntimeEnvironment.getApplication();
        CharSequence[] names = PackageUtils.getAppOpModeNames(context, MODES);
        assertEquals(context.getString(R.string.app_op_mode_allow), names[0]);
        assertEquals(context.getString(R.string.app_op_mode_ignore), names[1]);
        assertEquals(context.getString(R.string.app_op_mode_deny), names[2]);
        assertEquals(context.getString(R.string.app_op_mode_default), names[3]);
        assertEquals(context.getString(R.string.app_op_mode_foreground), names[4]);
    }

    @Test
    public void aModeFieldAcceptsTheTranslatedNameTheEnglishNameOrANumber() {
        List<CharSequence> labels = Arrays.asList("Разрешить", "Игнорировать", "Запретить", "По умолчанию",
                "Только в активном режиме");
        assertEquals(AppOpsManager.MODE_ERRORED, PackageUtils.parseAppOpMode(" Запретить ", MODES, labels));
        assertEquals(AppOpsManager.MODE_IGNORED, PackageUtils.parseAppOpMode("ignore", MODES, labels));
        assertEquals(AppOpsManager.MODE_FOREGROUND, PackageUtils.parseAppOpMode("Foreground", MODES, labels));
        assertEquals(AppOpsManager.MODE_DEFAULT, PackageUtils.parseAppOpMode("3", MODES, labels));
        assertThrows(IllegalArgumentException.class, () -> PackageUtils.parseAppOpMode("maybe", MODES, labels));
        assertThrows(IllegalArgumentException.class, () -> PackageUtils.parseAppOpMode(null, MODES, labels));
    }
}
