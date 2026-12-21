// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.main;

/**
 * Always-enabled concrete target activity for the switchable launcher icon aliases
 * ({@code SplashActivity}, {@code SplashAliasNgMark}, {@code SplashAliasNeutral},
 * {@code SplashAliasMonochrome}).
 *
 * <p>Keeping the target activity separate from the toggleable {@code SplashActivity}
 * alias ensures disabling the default icon never disables the target of the alternate
 * launcher aliases, which previously caused Android launchers to redirect pinned home
 * screen shortcuts to File Manager (#129).
 */
public class SplashTargetActivity extends SplashActivity {
}
