// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.servermanager;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;

public class LocalServerDozeReconnectTest {
    @Test
    public void recognizesDozeAndSocketDisconnectExceptionsAsRecoverable() {
        assertTrue(LocalServer.isRecoverableServerDisconnect(new SocketTimeoutException("read timed out")));
        assertTrue(LocalServer.isRecoverableServerDisconnect(new EOFException("unexpected EOF")));
        assertTrue(LocalServer.isRecoverableServerDisconnect(new ConnectException("Connection refused")));
        assertTrue(LocalServer.isRecoverableServerDisconnect(new SocketException("Broken pipe")));
        assertTrue(LocalServer.isRecoverableServerDisconnect(new IOException("wrapped", new SocketException("Connection reset"))));
    }

    @Test
    public void doesNotTreatNonDisconnectIoErrorsAsRecoverable() {
        assertFalse(LocalServer.isRecoverableServerDisconnect(null));
        assertFalse(LocalServer.isRecoverableServerDisconnect(new FileNotFoundException("missing")));
        assertFalse(LocalServer.isRecoverableServerDisconnect(new IOException("protocol error")));
    }
}
