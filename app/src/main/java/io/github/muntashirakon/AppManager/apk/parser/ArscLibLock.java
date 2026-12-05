// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.apk.parser;

/**
 * The one lock every ARSCLib read and write in the app holds.
 * <p>
 * ARSCLib decodes and encodes string pools through shared static {@code CharsetDecoder}s and
 * {@code CharsetEncoder}s ({@code StringBlock.UTF8_DECODER}, {@code StringItem}'s UTF-16 ones).
 * Those aren't thread-safe, and Android's ICU decoder used from two threads at once fails with
 * {@code CoderMalfunctionError: IllegalArgumentException: newPosition > limit}, an {@code Error}
 * no caller expects. The file manager loads bundle icons on several threads, so two manifests were
 * being read at once (#122). Reentrant, so code already holding it can call into code that takes it.
 */
final class ArscLibLock {
    static final Object LOCK = new Object();

    private ArscLibLock() {
    }
}
