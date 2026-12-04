// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.profiles;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.DialogInterface;
import android.os.Looper;
import android.text.TextUtils;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

import java.util.ArrayList;
import java.util.List;

import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.view.TextInputLayoutCompat;

/**
 * The New profile dialog said under the name that spaces aren't allowed (most translations still did), though a
 * name with spaces saves as typed (#95). The line is gone.
 */
@RunWith(RobolectricTestRunner.class)
public class NewProfileNameHintTest {
    private ActivityController<AppCompatActivity> mController;
    private final List<String> mCreated = new ArrayList<>();

    @Before
    public void setUp() {
        mController = Robolectric.buildActivity(AppCompatActivity.class);
        mController.get().setTheme(R.style.AppTheme_V2);
        mController.setup();
    }

    @After
    public void tearDown() {
        mController.pause().stop().destroy();
    }

    @Test
    public void theNameFieldHasNoLineAboutSpaces() {
        AlertDialog dialog = show();
        TextInputLayout layout = TextInputLayoutCompat.fromTextInputEditText(dialog.findViewById(R.id.name));

        assertTrue(String.valueOf(layout.getHelperText()), TextUtils.isEmpty(layout.getHelperText()));
    }

    @Test
    public void aNameWithSpacesIsCreatedAsTyped() {
        AlertDialog dialog = show();
        TextInputEditText name = dialog.findViewById(R.id.name);

        name.setText("Work apps on the go");
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(1, mCreated.size());
        assertEquals("Work apps on the go", mCreated.get(0));
    }

    private AlertDialog show() {
        NewProfileDialogFragment fragment = NewProfileDialogFragment.getInstance(
                (newProfileName, type) -> mCreated.add(newProfileName));
        fragment.show(mController.get().getSupportFragmentManager(), NewProfileDialogFragment.TAG);
        shadowOf(Looper.getMainLooper()).idle();
        return (AlertDialog) fragment.requireDialog();
    }
}
