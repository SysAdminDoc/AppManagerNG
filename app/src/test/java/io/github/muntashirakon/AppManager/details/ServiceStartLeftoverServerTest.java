// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.details;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.pm.ApplicationInfo;
import android.content.pm.ServiceInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.muntashirakon.AppManager.details.struct.AppDetailsServiceItem;
import io.github.muntashirakon.AppManager.ipc.FakeLeftoverServer;
import io.github.muntashirakon.AppManager.settings.Ops;

/**
 * #92 on an S22 in No-root: DNSFilterService (exported, guarded by BIND_VPN_SERVICE) had its Start button on when
 * the tab first drew and off after a filter change. The rows were loaded while a server left over from root or ADB
 * mode was still bound, and the loader asked that server whether it holds the permission and whether it's root. The
 * app's own startService is the only route No-root has, so the row has to read the same with or without that server.
 */
@RunWith(RobolectricTestRunner.class)
public class ServiceStartLeftoverServerTest {
    private static final String VPN_PERMISSION = "android.permission.BIND_VPN_SERVICE";

    private boolean mRootBefore;

    @Before
    public void setUp() throws ReflectiveOperationException {
        mRootBefore = rootFlag().getBoolean(null);
        rootFlag().setBoolean(null, false);
    }

    @After
    public void tearDown() throws ReflectiveOperationException {
        rootFlag().setBoolean(null, mRootBefore);
    }

    @Test
    public void noRootStartIsOffForAGuardedServiceEvenWithALeftoverRootServer() throws Exception {
        ServiceInfo dnsFilter = service("dnsfilter.android.DNSFilterService", true, VPN_PERMISSION);
        boolean withoutServer = canStartAsDrawnInNoRoot(dnsFilter);
        boolean withServer;
        try (FakeLeftoverServer ignored = FakeLeftoverServer.bind(0)) {
            withServer = canStartAsDrawnInNoRoot(dnsFilter);
        }

        assertFalse("Start was on without any server", withoutServer);
        assertFalse("a leftover root server turned Start on in No-root", withServer);
    }

    @Test
    public void noRootLeftoverServerDoesNotMoveAGuardedServiceOutOfNeedsRoot() throws Exception {
        ServiceInfo dnsFilter = service("dnsfilter.android.DNSFilterService", true, VPN_PERMISSION);
        try (FakeLeftoverServer ignored = FakeLeftoverServer.bind(0)) {
            assertTrue(needsPrivilege(dnsFilter));
        }
    }

    @Test
    public void anOpenExportedServiceStartsInNoRootEitherWay() throws Exception {
        ServiceInfo open = service("example.OpenService", true, null);
        boolean withoutServer = canStartAsDrawnInNoRoot(open);
        boolean withServer;
        try (FakeLeftoverServer ignored = FakeLeftoverServer.bind(0)) {
            withServer = canStartAsDrawnInNoRoot(open);
        }

        assertTrue(withoutServer);
        assertEquals(withoutServer, withServer);
    }

    @Test
    public void rootModeStillStartsAGuardedService() throws Exception {
        rootFlag().setBoolean(null, true);
        ServiceInfo dnsFilter = service("dnsfilter.android.DNSFilterService", true, VPN_PERMISSION);
        try (FakeLeftoverServer ignored = FakeLeftoverServer.bind(0)) {
            AppDetailsServiceItem item = loaded(dnsFilter);

            assertTrue(ComponentRunFilter.canRunNow(item, ComponentRunFilter.privilegedNow()));
        }
    }

    /** The row as the loader builds it, drawn with the tab's No-root answer. */
    private static boolean canStartAsDrawnInNoRoot(@NonNull ServiceInfo info) throws ReflectiveOperationException {
        return ComponentRunFilter.canRunNow(loaded(info), false);
    }

    @NonNull
    private static AppDetailsServiceItem loaded(@NonNull ServiceInfo info) throws ReflectiveOperationException {
        AppDetailsServiceItem item = new AppDetailsServiceItem(info);
        item.canLaunch = (boolean) viewModelHelper("canLaunchService").invoke(null, info, 0);
        item.needsPrivilege = needsPrivilege(info);
        return item;
    }

    private static boolean needsPrivilege(@NonNull ServiceInfo info) throws ReflectiveOperationException {
        return (boolean) viewModelHelper("serviceNeedsPrivilege").invoke(null, info, 0);
    }

    @NonNull
    private static Method viewModelHelper(@NonNull String name) throws NoSuchMethodException {
        Method method = AppDetailsViewModel.class.getDeclaredMethod(name, ServiceInfo.class, int.class);
        method.setAccessible(true);
        return method;
    }

    @NonNull
    private static ServiceInfo service(@NonNull String name, boolean exported, @Nullable String permission) {
        ServiceInfo info = new ServiceInfo();
        info.name = name;
        info.packageName = "dnsfilter.android";
        info.exported = exported;
        info.permission = permission;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = "dnsfilter.android";
        return info;
    }

    @NonNull
    private static Field rootFlag() throws NoSuchFieldException {
        Field field = Ops.class.getDeclaredField("sIsRoot");
        field.setAccessible(true);
        return field;
    }
}
