// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.ipc;

import android.os.Binder;

import androidx.annotation.NonNull;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;

import io.github.muntashirakon.AppManager.IAMService;

/**
 * Puts a bound privileged server in front of {@link LocalServices#getAmService()} without starting
 * one: only {@code getUid()} answers. A server left over from ADB or root mode stays bound like this
 * after a switch to No-root, so code that asks "who is the server?" sees uid 0 or 2000 while the
 * app runs unprivileged. Always {@link #close()} it, the binder slot is process-wide.
 */
public final class FakeLeftoverServer implements AutoCloseable {
    private static final String DESCRIPTOR = "io.github.muntashirakon.AppManager.IAMService";

    private final Object mWrapper;
    private final Field mBinderField;

    @NonNull
    public static FakeLeftoverServer bind(int uid) throws ReflectiveOperationException {
        return new FakeLeftoverServer(uid);
    }

    private FakeLeftoverServer(int uid) throws ReflectiveOperationException {
        Binder binder = new Binder();
        IAMService service = (IAMService) Proxy.newProxyInstance(IAMService.class.getClassLoader(),
                new Class<?>[]{IAMService.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getUid":
                            return uid;
                        case "asBinder":
                            return binder;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        case "toString":
                            return "FakeLeftoverServer(uid=" + uid + ")";
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
        binder.attachInterface(service, DESCRIPTOR);
        Field wrapperField = LocalServices.class.getDeclaredField("sAMServiceConnectionWrapper");
        wrapperField.setAccessible(true);
        mWrapper = wrapperField.get(null);
        mBinderField = ServiceConnectionWrapper.class.getDeclaredField("mIBinder");
        mBinderField.setAccessible(true);
        mBinderField.set(mWrapper, binder);
    }

    @Override
    public void close() throws ReflectiveOperationException {
        mBinderField.set(mWrapper, null);
    }
}
