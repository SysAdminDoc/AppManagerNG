// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.batchops;

import android.app.AppOpsManager;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.RemoteException;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;

import io.github.muntashirakon.AppManager.apk.installer.AppArchiveManager;
import io.github.muntashirakon.AppManager.compat.AppOpsManagerCompat;
import io.github.muntashirakon.AppManager.compat.ApplicationInfoCompat;
import io.github.muntashirakon.AppManager.compat.PackageManagerCompat;
import io.github.muntashirakon.AppManager.logs.Log;
import io.github.muntashirakon.AppManager.types.UserPackagePair;
import io.github.muntashirakon.AppManager.utils.FreezeUtils;
import io.github.muntashirakon.AppManager.utils.PackageUtils;

public final class PackageStateVerifier {
    /**
     * What re-reading the system state after an operation established.
     *
     * <p>The distinction between {@link #UNVERIFIED} and {@link #CONTRADICTED} matters: a state we
     * could not read is not evidence the operation failed. Treating it as failure would report
     * working operations as broken, which is the mirror image of the silent no-op this check
     * exists to catch.
     */
    public enum Outcome {
        /** The system reports the state the operation was supposed to produce. */
        VERIFIED,
        /** The state could not be read, so the operation is neither confirmed nor contradicted. */
        UNVERIFIED,
        /** The system reports a state incompatible with the operation having taken effect. */
        CONTRADICTED,
    }

    private static final String TAG = PackageStateVerifier.class.getSimpleName();

    private static final int QUERY_FLAGS = PackageManagerCompat.MATCH_UNINSTALLED_PACKAGES
            | PackageManagerCompat.MATCH_DISABLED_COMPONENTS
            | PackageManagerCompat.MATCH_STATIC_SHARED_AND_SDK_LIBRARIES;

    private PackageStateVerifier() {
    }

    @VisibleForTesting
    public interface StateReader {
        boolean isInstalled(@NonNull UserPackagePair pair) throws Throwable;

        boolean isFrozen(@NonNull UserPackagePair pair) throws Throwable;

        boolean isArchived(@NonNull UserPackagePair pair) throws Throwable;

        boolean isBackgroundRunDisabled(@NonNull UserPackagePair pair) throws Throwable;
    }

    public static boolean shouldVerify(@BatchOpsManager.OpType int op) {
        switch (op) {
            case BatchOpsManager.OP_ADVANCED_FREEZE:
            case BatchOpsManager.OP_ARCHIVE:
            case BatchOpsManager.OP_DISABLE_BACKGROUND:
            case BatchOpsManager.OP_FREEZE:
            case BatchOpsManager.OP_INSTALL_EXISTING:
            case BatchOpsManager.OP_UNARCHIVE:
            case BatchOpsManager.OP_UNFREEZE:
            case BatchOpsManager.OP_UNINSTALL:
                return true;
            default:
                return false;
        }
    }

    @Nullable
    private static volatile StateReader sTestingReader;

    @VisibleForTesting
    public static void setStateReaderForTesting(@Nullable StateReader reader) {
        sTestingReader = reader;
    }

    @NonNull
    public static Outcome verifyAgainstAndroidState(@BatchOpsManager.OpType int op,
                                                    @NonNull UserPackagePair pair) {
        StateReader reader = sTestingReader;
        return verifyAgainstState(op, pair, reader != null ? reader : AndroidStateReader.INSTANCE);
    }

    @NonNull
    static Outcome verifyAgainstState(@BatchOpsManager.OpType int op,
                                      @NonNull UserPackagePair pair,
                                      @NonNull StateReader reader) {
        if (!shouldVerify(op)) {
            return Outcome.UNVERIFIED;
        }
        try {
            return matchesExpectedState(op, pair, reader) ? Outcome.VERIFIED : Outcome.CONTRADICTED;
        } catch (Throwable th) {
            // Reading the state can fail for reasons that say nothing about the operation — the
            // privileged channel dropping, or the package being queried by a user we cannot see.
            Log.w(TAG, "Could not read back state for %s after op %d.", th, pair, op);
            return Outcome.UNVERIFIED;
        }
    }

    static boolean matchesExpectedState(@BatchOpsManager.OpType int op,
                                        @NonNull UserPackagePair pair,
                                        @NonNull StateReader reader) throws Throwable {
        {
            switch (op) {
                case BatchOpsManager.OP_ADVANCED_FREEZE:
                case BatchOpsManager.OP_FREEZE:
                    return reader.isInstalled(pair) && reader.isFrozen(pair);
                case BatchOpsManager.OP_UNFREEZE:
                    return reader.isInstalled(pair) && !reader.isFrozen(pair);
                case BatchOpsManager.OP_DISABLE_BACKGROUND:
                    return reader.isBackgroundRunDisabled(pair);
                case BatchOpsManager.OP_UNINSTALL:
                    return !reader.isInstalled(pair);
                case BatchOpsManager.OP_INSTALL_EXISTING:
                    return reader.isInstalled(pair);
                case BatchOpsManager.OP_ARCHIVE:
                    return reader.isInstalled(pair) && reader.isArchived(pair);
                case BatchOpsManager.OP_UNARCHIVE:
                    return reader.isInstalled(pair) && !reader.isArchived(pair);
                default:
                    return true;
            }
        }
    }

    @NonNull
    public static String getExpectedStateLabel(@BatchOpsManager.OpType int op) {
        switch (op) {
            case BatchOpsManager.OP_ADVANCED_FREEZE:
            case BatchOpsManager.OP_FREEZE:
                return "installed+frozen";
            case BatchOpsManager.OP_UNFREEZE:
                return "installed+not-frozen";
            case BatchOpsManager.OP_DISABLE_BACKGROUND:
                return "background-appops-ignored";
            case BatchOpsManager.OP_UNINSTALL:
                return "not-installed";
            case BatchOpsManager.OP_INSTALL_EXISTING:
                return "installed";
            case BatchOpsManager.OP_ARCHIVE:
                return "installed+archived";
            case BatchOpsManager.OP_UNARCHIVE:
                return "installed+not-archived";
            default:
                return "unchanged";
        }
    }

    private static final class AndroidStateReader implements StateReader {
        static final AndroidStateReader INSTANCE = new AndroidStateReader();

        private AndroidStateReader() {
        }

        @WorkerThread
        @Override
        public boolean isInstalled(@NonNull UserPackagePair pair) throws RemoteException {
            try {
                ApplicationInfo applicationInfo = PackageManagerCompat.getApplicationInfo(
                        pair.getPackageName(), QUERY_FLAGS, pair.getUserId());
                return ApplicationInfoCompat.isInstalled(applicationInfo);
            } catch (PackageManager.NameNotFoundException e) {
                return false;
            }
        }

        @WorkerThread
        @Override
        public boolean isFrozen(@NonNull UserPackagePair pair) throws RemoteException {
            try {
                ApplicationInfo applicationInfo = PackageManagerCompat.getApplicationInfo(
                        pair.getPackageName(), QUERY_FLAGS, pair.getUserId());
                return FreezeUtils.isFrozen(applicationInfo);
            } catch (PackageManager.NameNotFoundException e) {
                return false;
            }
        }

        @WorkerThread
        @Override
        public boolean isArchived(@NonNull UserPackagePair pair) throws RemoteException {
            try {
                PackageInfo packageInfo = PackageManagerCompat.getPackageInfo(
                        pair.getPackageName(), QUERY_FLAGS, pair.getUserId());
                return AppArchiveManager.isArchived(packageInfo);
            } catch (PackageManager.NameNotFoundException e) {
                return false;
            }
        }

        @WorkerThread
        @Override
        public boolean isBackgroundRunDisabled(@NonNull UserPackagePair pair) throws RemoteException {
            int uid = PackageUtils.getAppUid(pair);
            if (uid == -1) {
                return false;
            }
            AppOpsManagerCompat appOpsManager = new AppOpsManagerCompat();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    && appOpsManager.checkOperation(AppOpsManagerCompat.OP_RUN_IN_BACKGROUND, uid,
                    pair.getPackageName()) != AppOpsManager.MODE_IGNORED) {
                return false;
            }
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.P
                    || appOpsManager.checkOperation(AppOpsManagerCompat.OP_RUN_ANY_IN_BACKGROUND, uid,
                    pair.getPackageName()) == AppOpsManager.MODE_IGNORED;
        }
    }
}
