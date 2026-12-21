// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.viewer.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;

import androidx.fragment.app.Fragment;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.util.List;

import io.github.muntashirakon.AppManager.utils.CpuUtils;

/**
 * Verifies AudioPlayerActivity keeps a single AudioPlayerDialogFragment across recreation
 * (rotation) and that AudioPlayerViewModel does not mark a newly created MediaPlayer as prepared
 * from a pre-rotation player's state.
 */
@RunWith(RobolectricTestRunner.class)
@Config(shadows = AudioPlayerRotationTest.NoNativeCpuUtilsShadow.class)
public class AudioPlayerRotationTest {
    @Test
    public void recreatingActivityKeepsExactlyOneDialogFragment() {
        Application app = ApplicationProvider.getApplicationContext();
        Intent intent = new Intent(app, AudioPlayerActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse("content://com.example.provider/track.mp3"), "audio/mpeg");

        ActivityController<AudioPlayerActivity> first = Robolectric
                .buildActivity(AudioPlayerActivity.class, intent)
                .setup();
        AudioPlayerActivity initialActivity = first.get();
        assertEquals(1, countAudioFragments(initialActivity));

        Bundle savedState = new Bundle();
        first.saveInstanceState(savedState).pause().stop().destroy();

        ActivityController<AudioPlayerActivity> recreated = Robolectric
                .buildActivity(AudioPlayerActivity.class, intent)
                .create(savedState)
                .start()
                .restoreInstanceState(savedState)
                .resume();
        AudioPlayerActivity secondActivity = recreated.get();
        assertEquals("Rotation must not stack a second AudioPlayerDialogFragment",
                1, countAudioFragments(secondActivity));
        assertNotNull(secondActivity.getSupportFragmentManager()
                .findFragmentByTag(AudioPlayerDialogFragment.TAG));
        recreated.pause().stop().destroy();
    }

    @Test
    public void viewModelRejectsFreshUnpreparedMediaPlayer() {
        Application app = ApplicationProvider.getApplicationContext();
        AudioPlayerViewModel viewModel = new AudioPlayerViewModel(app);
        MediaPlayer freshPlayer = new MediaPlayer();
        try {
            assertFalse(viewModel.isPreparedFor(null));
            assertFalse(viewModel.isPreparedFor(freshPlayer));
        } finally {
            freshPlayer.release();
        }
    }

    private static int countAudioFragments(AudioPlayerActivity activity) {
        int count = 0;
        List<Fragment> fragments = activity.getSupportFragmentManager().getFragments();
        for (Fragment fragment : fragments) {
            if (fragment instanceof AudioPlayerDialogFragment
                    && AudioPlayerDialogFragment.TAG.equals(fragment.getTag())) {
                ++count;
            }
        }
        return count;
    }

    @Implements(CpuUtils.class)
    public static class NoNativeCpuUtilsShadow {
        @Implementation
        protected static void __staticInitializer__() {
        }

        @Implementation
        protected static PowerManager.WakeLock getPartialWakeLock(String tag) {
            return null;
        }

        @Implementation
        protected static void releaseWakeLock(PowerManager.WakeLock wakeLock) {
        }
    }
}
