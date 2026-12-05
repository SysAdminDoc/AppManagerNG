// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.scanner;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.AppManager.R;

/**
 * Text-only vendor and category badges for the libraries the scanner finds (#82), worked out from the
 * android-libraries data the app already ships (package signatures and websites). No icons, no network.
 */
public final class LibraryMetadata {
    private LibraryMetadata() {
    }

    private static final Map<String, Integer> TYPE_LABELS = new HashMap<>();

    static {
        TYPE_LABELS.put("Utility", R.string.lib_type_utility);
        TYPE_LABELS.put("UI Component", R.string.lib_type_ui_component);
        TYPE_LABELS.put("Mobile Analytics", R.string.lib_type_mobile_analytics);
        TYPE_LABELS.put("Advertisement", R.string.lib_type_advertisement);
        TYPE_LABELS.put("Development Aid", R.string.lib_type_development_aid);
        TYPE_LABELS.put("Development Framework", R.string.lib_type_development_framework);
        TYPE_LABELS.put("Map", R.string.lib_type_map);
        TYPE_LABELS.put("Payment", R.string.lib_type_payment);
        TYPE_LABELS.put("Social Network", R.string.lib_type_social_network);
        TYPE_LABELS.put("App Market", R.string.lib_type_app_market);
        TYPE_LABELS.put("Game Engine", R.string.lib_type_game_engine);
    }

    /** The string resource for a library type from the shipped data, or 0 when it has none. */
    @StringRes
    public static int getTypeLabelRes(@Nullable String type) {
        Integer res = type != null ? TYPE_LABELS.get(type) : null;
        return res != null ? res : 0;
    }

    /** The library type in the app language. Types without a translation come back as they are. */
    @NonNull
    public static String getTypeLabel(@NonNull Context context, @Nullable String type) {
        int res = getTypeLabelRes(type);
        if (res != 0) {
            return context.getString(res);
        }
        return type != null ? type : "";
    }

    // Package namespaces whose owner is plain from the name. Matched as prefixes; the longest one wins.
    private static final String[][] VENDOR_BY_NAMESPACE = {
            {"com.google.", "Google"},
            {"com.android.", "Google"},
            {"android.", "Google"},
            {"androidx.", "Google"},
            {"io.flutter.", "Google"},
            {"org.chromium.", "Google"},
            {"com.firebase.", "Google"},
            {"com.crashlytics.", "Google"},
            {"com.facebook.", "Meta"},
            {"com.instagram.", "Meta"},
            {"com.oculus.", "Meta"},
            {"com.meta.", "Meta"},
            {"com.whatsapp.", "Meta"},
            {"com.squareup.", "Square"},
            {"com.tencent.", "Tencent"},
            {"com.qq.", "Tencent"},
            {"com.microsoft.", "Microsoft"},
            {"com.huawei.", "Huawei"},
            {"com.hihonor.", "Honor"},
            {"com.amazonaws.", "Amazon"},
            {"com.amazon.", "Amazon"},
            {"org.apache.", "Apache"},
            {"org.eclipse.", "Eclipse"},
            {"org.mozilla.", "Mozilla"},
            {"com.baidu.", "Baidu"},
            {"com.alibaba.", "Alibaba"},
            {"com.taobao.", "Alibaba"},
            {"com.aliexpress.", "Alibaba"},
            {"com.alipay.", "Alibaba"},
            {"com.umeng.", "Umeng"},
            {"com.bytedance.", "ByteDance"},
            {"com.ss.android.", "ByteDance"},
            {"com.yandex.", "Yandex"},
            {"ru.yandex.", "Yandex"},
            {"org.jetbrains.", "JetBrains"},
            {"kotlin.", "JetBrains"},
            {"kotlinx.", "JetBrains"},
            {"com.samsung.", "Samsung"},
            {"com.xiaomi.", "Xiaomi"},
            {"com.miui.", "Xiaomi"},
            {"com.adobe.", "Adobe"},
            {"com.airbnb.", "Airbnb"},
            {"com.spotify.", "Spotify"},
            {"com.twitter.", "Twitter"},
            {"com.uber.", "Uber"},
            {"com.unity3d.", "Unity"},
            {"io.sentry.", "Sentry"},
            {"com.mapbox.", "Mapbox"},
            {"com.applovin.", "AppLovin"},
            {"com.ironsource.", "ironSource"},
            {"com.adjust.", "Adjust"},
            {"com.appsflyer.", "AppsFlyer"},
            {"com.onesignal.", "OneSignal"},
            {"com.linecorp.", "LINE"},
            {"com.kakao.", "Kakao"},
            {"com.vk.", "VK"},
            {"io.reactivex.", "ReactiveX"},
            {"expo.modules.", "Expo"},
            {"org.whispersystems.", "Signal"},
            {"info.guardianproject.", "Guardian Project"},
    };

    // Code hosting accounts and website domains that belong to a vendor named above (lower case).
    private static final Map<String, String> VENDOR_BY_ACCOUNT = new HashMap<>();

    static {
        String[][] accounts = {
                {"google", "Google"}, {"googlesamples", "Google"}, {"android", "Google"}, {"googlecodelabs", "Google"},
                {"firebase", "Google"}, {"flutter", "Google"}, {"facebook", "Meta"}, {"facebookarchive", "Meta"},
                {"facebookincubator", "Meta"}, {"square", "Square"}, {"jetbrains", "JetBrains"}, {"kotlin", "JetBrains"},
                {"microsoft", "Microsoft"}, {"tencent", "Tencent"}, {"alibaba", "Alibaba"}, {"bytedance", "ByteDance"},
                {"yandex", "Yandex"}, {"getsentry", "Sentry"}, {"airbnb", "Airbnb"}, {"uber", "Uber"},
                {"spotify", "Spotify"}, {"mapbox", "Mapbox"}, {"aws", "Amazon"}, {"awslabs", "Amazon"},
                {"amzn", "Amazon"}, {"apache", "Apache"}, {"mozilla", "Mozilla"}, {"unity-technologies", "Unity"},
                {"reactivex", "ReactiveX"}, {"guardianproject", "Guardian Project"}, {"signalapp", "Signal"},
                {"huawei", "Huawei"}, {"xiaomi", "Xiaomi"}, {"samsung", "Samsung"},
        };
        for (String[] account : accounts) {
            VENDOR_BY_ACCOUNT.put(account[0], account[1]);
        }
        String[][] domains = {
                {"google.com", "Google"}, {"android.com", "Google"}, {"googlesource.com", "Google"},
                {"flutter.dev", "Google"}, {"firebase.com", "Google"}, {"facebook.com", "Meta"},
                {"reactnative.dev", "Meta"}, {"huawei.com", "Huawei"}, {"tencent.com", "Tencent"},
                {"qq.com", "Tencent"}, {"alibaba.com", "Alibaba"}, {"aliyun.com", "Alibaba"}, {"amap.com", "Alibaba"},
                {"163.com", "NetEase"}, {"mi.com", "Xiaomi"}, {"unity3d.com", "Unity"}, {"unity.com", "Unity"},
                {"amazon.com", "Amazon"}, {"adobe.com", "Adobe"}, {"microsoft.com", "Microsoft"},
                {"baidu.com", "Baidu"}, {"yandex.ru", "Yandex"}, {"yandex.com", "Yandex"}, {"samsung.com", "Samsung"},
                {"telegram.org", "Telegram"}, {"sentry.io", "Sentry"}, {"mapbox.com", "Mapbox"},
        };
        for (String[] domain : domains) {
            VENDOR_BY_ACCOUNT.put(domain[0], domain[1]);
        }
    }

    // Code hosts where the first path segment is the account that publishes the library.
    private static final Pattern CODE_HOST_ACCOUNT = Pattern.compile(
            "^https?://(?:www\\.)?(?:github\\.com|gitlab\\.com|bitbucket\\.org|gitee\\.com|codeberg\\.org)/([^/?#]+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NAMESPACE_ACCOUNT = Pattern.compile("^(?:com|io)\\.(?:github|gitlab)\\.([^.]+)\\.");
    private static final Pattern WEBSITE_HOST = Pattern.compile("^https?://([^/?#:]+)", Pattern.CASE_INSENSITIVE);

    // Hosts that say nothing about who makes a library.
    private static final Set<String> GENERIC_DOMAINS = new HashSet<>();

    static {
        String[] generic = {"github.com", "gitlab.com", "bitbucket.org", "gitee.com", "codeberg.org",
                "sourceforge.net", "mvnrepository.com", "maven.org", "jitpack.io", "bintray.com", "npmjs.com",
                "pub.dev", "github.io", "there-is-no-website.com", "there-is-no-website.nowebsite",
                "unknown.unknown", "f-droid.org", "example.com"};
        for (String domain : generic) {
            GENERIC_DOMAINS.add(domain);
        }
    }

    /**
     * Who makes the library, from its package signature or its website, or {@code null} when the data doesn't
     * say. Names the vendor when the namespace or account is a known one, otherwise the publishing account on a
     * code host, otherwise the website's domain.
     */
    @Nullable
    public static String getVendor(@Nullable String signature, @Nullable String website) {
        if (signature != null && !signature.isEmpty()) {
            String probe = signature.endsWith(".") ? signature : signature + ".";
            String best = null;
            int bestLength = 0;
            for (String[] namespace : VENDOR_BY_NAMESPACE) {
                if (namespace[0].length() > bestLength && probe.startsWith(namespace[0])) {
                    best = namespace[1];
                    bestLength = namespace[0].length();
                }
            }
            if (best != null) {
                return best;
            }
        }
        if (website != null && !website.isEmpty()) {
            Matcher account = CODE_HOST_ACCOUNT.matcher(website);
            if (account.find()) {
                return accountName(account.group(1));
            }
        }
        if (signature != null) {
            Matcher account = NAMESPACE_ACCOUNT.matcher(signature + ".");
            if (account.find()) {
                return accountName(account.group(1));
            }
        }
        if (website != null && !website.isEmpty()) {
            Matcher host = WEBSITE_HOST.matcher(website);
            if (host.find()) {
                String hostName = host.group(1).toLowerCase(Locale.ROOT);
                if (hostName.endsWith(".github.io") || hostName.endsWith(".gitlab.io")) {
                    // Project pages: the subdomain is the account.
                    return accountName(host.group(1).substring(0, hostName.indexOf('.')));
                }
                String domain = registrableDomain(hostName);
                if (domain != null && !GENERIC_DOMAINS.contains(domain)) {
                    String vendor = VENDOR_BY_ACCOUNT.get(domain);
                    return vendor != null ? vendor : domain;
                }
            }
        }
        return null;
    }

    @NonNull
    private static String accountName(@NonNull String account) {
        String vendor = VENDOR_BY_ACCOUNT.get(account.toLowerCase(Locale.ROOT));
        return vendor != null ? vendor : account;
    }

    /** What a library row is found by: its name, vendor, category and packages, in lower case. */
    @NonNull
    public static String buildSearchKey(@Nullable CharSequence... parts) {
        StringBuilder sb = new StringBuilder();
        if (parts != null) {
            for (CharSequence part : parts) {
                if (part == null || part.length() == 0) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(part);
            }
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    /** example.co.jp from www.example.co.jp, example.com from docs.example.com. */
    @Nullable
    static String registrableDomain(@NonNull String host) {
        String[] labels = host.split("\\.");
        if (labels.length < 2) {
            return null;
        }
        int keep = 2;
        String secondLevel = labels[labels.length - 2];
        if (labels.length >= 3 && labels[labels.length - 1].length() == 2
                && (secondLevel.equals("co") || secondLevel.equals("com") || secondLevel.equals("net")
                || secondLevel.equals("org") || secondLevel.equals("ac") || secondLevel.equals("ne")
                || secondLevel.equals("or") || secondLevel.equals("gov"))) {
            keep = 3;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = labels.length - keep; i < labels.length; ++i) {
            if (sb.length() > 0) {
                sb.append('.');
            }
            sb.append(labels[i]);
        }
        return sb.toString();
    }
}
