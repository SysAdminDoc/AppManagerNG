// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.i18n;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import io.github.muntashirakon.AppManager.R;

/** #31: exported language files carry the instructions in the app's language too. */
@RunWith(RobolectricTestRunner.class)
public class LanguageFileInstructionsTest {
    private static final String MAIN = "Remplissez chaque traduction.";
    private static final String DEBLOAT = "La section debloat se traduit de la meme facon.";

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @Test
    public void templatesCarryTheTranslatedInstructions() throws Exception {
        LanguagePackManager manager = new LanguagePackManager(mContext);
        LanguagePackWriter.LocalInstructions local = new LanguagePackWriter.LocalInstructions(MAIN, DEBLOAT);

        JSONObject template = new JSONObject(manager.template(null, local));
        assertEquals(LanguagePackWriter.INSTRUCTIONS, template.getString("instructions"));
        assertEquals(MAIN, template.getString("instructions_translated"));

        JSONObject debloat = new JSONObject(manager.debloatTemplate(null, local));
        assertEquals(MAIN + " " + DEBLOAT, debloat.getString("instructions_translated"));
    }

    @Test
    public void englishInstructionsAreNotRepeated() throws Exception {
        LanguagePackManager manager = new LanguagePackManager(mContext);
        LanguagePackWriter.LocalInstructions english = new LanguagePackWriter.LocalInstructions(
                mContext.getString(R.string.language_files_instructions),
                mContext.getString(R.string.language_files_instructions_debloat));
        assertFalse(new JSONObject(manager.template(null, english)).has("instructions_translated"));
        assertFalse(new JSONObject(manager.template(null, null)).has("instructions_translated"));
    }

    @Test
    public void filesWithTranslatedInstructionsStillImport() throws Exception {
        LanguagePackManager manager = new LanguagePackManager(mContext);
        String json = manager.template("ru", new LanguagePackWriter.LocalInstructions(MAIN, DEBLOAT));
        LanguagePack pack = LanguagePackReader.read(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals("ru", pack.code);
        assertFalse(pack.entries.isEmpty());
    }
}
