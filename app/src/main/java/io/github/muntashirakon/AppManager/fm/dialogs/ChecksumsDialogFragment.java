// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.muntashirakon.AppManager.fm.dialogs;

import static io.github.muntashirakon.AppManager.utils.UIUtils.displayLongToast;

import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.os.BundleCompat;
import androidx.core.util.Pair;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

import org.bouncycastle.jce.provider.BouncyCastleProvider;

import java.io.InputStream;
import java.security.MessageDigest;
import java.security.Provider;
import java.security.Security;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

import aosp.libcore.util.HexEncoding;
import io.github.muntashirakon.AppManager.R;
import io.github.muntashirakon.AppManager.databinding.DialogChecksumsBinding;
import io.github.muntashirakon.AppManager.databinding.ItemTextInputLayoutMonospaceBinding;
import io.github.muntashirakon.AppManager.fm.FmUtils;
import io.github.muntashirakon.AppManager.utils.ClipboardUtils;
import io.github.muntashirakon.AppManager.utils.DigestUtils;
import io.github.muntashirakon.AppManager.utils.ThreadUtils;
import io.github.muntashirakon.adapters.SelectedArrayAdapter;
import io.github.muntashirakon.dialog.DialogTitleBuilder;
import io.github.muntashirakon.io.IoUtils;
import io.github.muntashirakon.io.Path;
import io.github.muntashirakon.io.Paths;
import io.github.muntashirakon.util.AccessibilityUtils;
import io.github.muntashirakon.view.TextInputLayoutCompat;
import io.github.muntashirakon.widget.TextInputTextView;
import io.github.muntashirakon.AppManager.logs.Log;

public class ChecksumsDialogFragment extends DialogFragment {
    public static final String TAG = ChecksumsDialogFragment.class.getSimpleName();

    private static final String ARG_PATH = "path";
    private static final Pattern NUMERIC_OID_PATTERN = Pattern.compile("^\\d+(\\.\\d+)+$");

    @NonNull
    public static ChecksumsDialogFragment getInstance(@NonNull Path path) {
        ChecksumsDialogFragment fragment = new ChecksumsDialogFragment();
        Bundle args = new Bundle();
        args.putParcelable(ARG_PATH, path.getUri());
        fragment.setArguments(args);
        return fragment;
    }

    private Path mPath;
    private DialogChecksumsBinding mBinding;
    private ChecksumsViewModel mViewModel;
    private ChecksumsRecyclerViewAdapter mAdapter;

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        mViewModel = new ViewModelProvider(this).get(ChecksumsViewModel.class);
        mPath = Paths.get(Objects.requireNonNull(BundleCompat.getParcelable(requireArguments(), ARG_PATH, Uri.class)));
        mAdapter = new ChecksumsRecyclerViewAdapter();
        mBinding = DialogChecksumsBinding.inflate(requireActivity().getLayoutInflater());
        mBinding.recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        mBinding.recyclerView.setAdapter(mAdapter);
        SelectedArrayAdapter<String> algorithmsAdapter = new SelectedArrayAdapter<>(requireContext(),
                io.github.muntashirakon.ui.R.layout.auto_complete_dropdown_item_small, getAlgorithms());
        mBinding.spinner.setAdapter(algorithmsAdapter);
        mBinding.action.setOnClickListener(v -> {
            String algorithm = mBinding.spinner.getEditText().getText().toString().trim();
            if (!algorithm.isEmpty()) {
                mViewModel.loadChecksum(algorithm, mPath);
            }
        });
        mBinding.text.setVisibility(View.GONE);
        DialogTitleBuilder titleBuilder = new DialogTitleBuilder(requireActivity())
                .setTitle(R.string.checksums)
                .setSubtitle(FmUtils.getPathDisplayName(mPath))
                .setEndIcon(R.drawable.ic_content_paste, v -> {
                    String data = ClipboardUtils.readHashValueFromClipboard(v.getContext());
                    String matchedAlgo = data != null ? findMatchingAlgorithm(data) : null;
                    displayLongToast(buildClipboardVerificationMessage(v.getContext(), data, matchedAlgo));
                })
                .setEndIconContentDescription(R.string.paste);
        return new MaterialAlertDialogBuilder(requireActivity())
                .setCustomTitle(titleBuilder.build())
                .setView(mBinding.getRoot())
                .setNegativeButton(R.string.close, null)
                .create();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        if (mViewModel != null) {
            mViewModel.getChecksumsLiveData().observe(getViewLifecycleOwner(), map -> mAdapter.setDefaultList(map));
            mViewModel.getChecksumLiveData().observe(getViewLifecycleOwner(), algoHashPair -> {
                if (algoHashPair == null || algoHashPair.second == null) {
                    mBinding.text.setVisibility(View.GONE);
                    return;
                }
                mBinding.text.setVisibility(View.VISIBLE);
                mBinding.text.setText(algoHashPair.second);
                TextInputLayoutCompat.fromTextInputEditText(mBinding.text).setHint(algoHashPair.first);
                AccessibilityUtils.requestAccessibilityFocus(mBinding.text);
            });
            mViewModel.loadChecksums(mPath);
        }
    }

    @Nullable
    private String findMatchingAlgorithm(@NonNull String candidateHash) {
        String matched = mAdapter.findMatchingAlgorithm(candidateHash);
        if (matched != null) {
            return matched;
        }
        if (mViewModel != null) {
            Pair<String, String> custom = mViewModel.getChecksumLiveData().getValue();
            if (custom != null && custom.first != null && custom.second != null
                    && custom.second.equalsIgnoreCase(candidateHash)) {
                return custom.first;
            }
        }
        return null;
    }

    @VisibleForTesting
    @NonNull
    static String buildClipboardVerificationMessage(@NonNull Context context,
                                                    @Nullable String clipboardHash,
                                                    @Nullable String matchedAlgorithm) {
        if (clipboardHash == null || clipboardHash.trim().isEmpty()) {
            return context.getString(R.string.checksum_clipboard_no_valid_hash);
        }
        if (matchedAlgorithm != null) {
            if (isUnreliableAlgorithmLabel(matchedAlgorithm)) {
                return context.getString(R.string.checksum_verified_with_unreliable_algorithm, matchedAlgorithm);
            }
            return context.getString(R.string.checksum_verified_with_algorithm, matchedAlgorithm);
        }
        return context.getString(R.string.not_verified);
    }

    static boolean isUnreliableAlgorithmLabel(@NonNull String algorithmLabel) {
        return algorithmLabel.startsWith(DigestUtils.CRC32)
                || algorithmLabel.startsWith(DigestUtils.MD5)
                || algorithmLabel.startsWith(DigestUtils.SHA_1);
    }

    @VisibleForTesting
    static boolean isSupportedMessageDigestAlgorithm(@Nullable String algorithm) {
        if (algorithm == null) {
            return false;
        }
        String trimmed = algorithm.trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        // Filter out BouncyCastle OID aliases (OID.x.y.z or raw dotted numeric OIDs)
        // and fixed-block Haraka digests that fail on arbitrary file lengths (#156).
        if (upper.startsWith("OID.") || NUMERIC_OID_PATTERN.matcher(trimmed).matches()) {
            return false;
        }
        return !upper.startsWith("HARAKA");
    }

    @VisibleForTesting
    @NonNull
    static List<String> filterAlgorithms(@NonNull Collection<String> rawAlgorithms) {
        Map<String, String> unique = new LinkedHashMap<>();
        for (String algorithm : rawAlgorithms) {
            if (!isSupportedMessageDigestAlgorithm(algorithm)) {
                continue;
            }
            String trimmed = algorithm.trim();
            String key = trimmed.toUpperCase(Locale.ROOT);
            if (!unique.containsKey(key)) {
                unique.put(key, trimmed);
            }
        }
        List<String> sorted = new ArrayList<>(unique.values());
        Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
        return sorted;
    }

    @VisibleForTesting
    @NonNull
    static List<String> getAlgorithms() {
        Provider provider = Security.getProvider(BouncyCastleProvider.PROVIDER_NAME);
        if (provider == null) {
            return Collections.emptyList();
        }
        List<String> raw = new ArrayList<>();
        for (Provider.Service service : provider.getServices()) {
            if ("MessageDigest".equals(service.getType())) {
                raw.add(service.getAlgorithm());
            }
        }
        return filterAlgorithms(raw);
    }

    private static class ChecksumsRecyclerViewAdapter extends RecyclerView.Adapter<ChecksumsRecyclerViewAdapter.ViewHolder> {
        @NonNull
        private final List<Map.Entry<String, String>> mNameChecksumMap = new ArrayList<>();

        @Nullable
        String findMatchingAlgorithm(@NonNull String candidateHash) {
            synchronized (mNameChecksumMap) {
                for (Map.Entry<String, String> digest : mNameChecksumMap) {
                    if (digest.getValue().equalsIgnoreCase(candidateHash)) {
                        return digest.getKey();
                    }
                }
            }
            return null;
        }

        public void setDefaultList(@NonNull Map<String, String> map) {
            synchronized (mNameChecksumMap) {
                io.github.muntashirakon.util.AdapterUtils.notifyDataSetChanged(this, mNameChecksumMap,
                        new ArrayList<>(map.entrySet()),
                        new androidx.recyclerview.widget.DiffUtil.ItemCallback<Map.Entry<String, String>>() {
                            @Override
                            public boolean areItemsTheSame(@NonNull Map.Entry<String, String> oldItem,
                                                           @NonNull Map.Entry<String, String> newItem) {
                                return Objects.equals(oldItem.getKey(), newItem.getKey());
                            }

                            @Override
                            public boolean areContentsTheSame(@NonNull Map.Entry<String, String> oldItem,
                                                              @NonNull Map.Entry<String, String> newItem) {
                                return Objects.equals(oldItem.getKey(), newItem.getKey())
                                        && Objects.equals(oldItem.getValue(), newItem.getValue());
                            }
                        });
            }
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ItemTextInputLayoutMonospaceBinding binding = ItemTextInputLayoutMonospaceBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false);
            return new ViewHolder(binding);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Map.Entry<String, String> entry;
            synchronized (mNameChecksumMap) {
                entry = mNameChecksumMap.get(position);
            }
            holder.input.setHint(entry.getKey());
            holder.textView.setText(entry.getValue());
        }

        @Override
        public int getItemCount() {
            synchronized (mNameChecksumMap) {
                return mNameChecksumMap.size();
            }
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            final TextInputLayout input;
            final TextInputTextView textView;

            public ViewHolder(@NonNull ItemTextInputLayoutMonospaceBinding binding) {
                super(binding.getRoot());
                input = binding.getRoot();
                textView = (TextInputTextView) Objects.requireNonNull(input.getEditText());
            }
        }
    }

    public static class ChecksumsViewModel extends AndroidViewModel {
        private final MutableLiveData<Map<String, String>> mChecksumsLiveData = new MutableLiveData<>();
        private final MutableLiveData<Pair<String, String>> mChecksumLiveData = new MutableLiveData<>();

        public ChecksumsViewModel(@NonNull Application application) {
            super(application);
        }

        public LiveData<Map<String, String>> getChecksumsLiveData() {
            return mChecksumsLiveData;
        }

        public LiveData<Pair<String, String>> getChecksumLiveData() {
            return mChecksumLiveData;
        }

        public void loadChecksum(@NonNull String algo, @NonNull Path path) {
            ThreadUtils.postOnBackgroundThread(() -> {
                try {
                    MessageDigest digest = MessageDigest.getInstance(algo, BouncyCastleProvider.PROVIDER_NAME);
                    try (InputStream is = path.openInputStream()) {
                        byte[] buffer = new byte[IoUtils.DEFAULT_BUFFER_SIZE];
                        int length;
                        while ((length = is.read(buffer)) != -1) {
                            digest.update(buffer, 0, length);
                        }
                    }
                    mChecksumLiveData.postValue(new Pair<>(algo, HexEncoding.encodeToString(digest.digest(), false)));
                } catch (Exception e) {
                    Log.w(TAG, e);
                    mChecksumLiveData.postValue(new Pair<>(null, null));
                }
            });
        }

        public void loadChecksums(@NonNull Path path) {
            ThreadUtils.postOnBackgroundThread(() -> {
                try {
                    mChecksumsLiveData.postValue(generateChecksums(path));
                } catch (Exception e) {
                    Log.w(TAG, e);
                    mChecksumsLiveData.postValue(Collections.emptyMap());
                }
            });
        }

        private Map<String, String> generateChecksums(@NonNull Path path) throws Exception {
            String[] nativeAlgo = new String[]{"MD5", "SHA-1", "SHA-256", "SHA-512"};
            String[] bcAlgo = new String[]{"SHA3-256", "SHA3-512"};
            MessageDigest[] messageDigests = new MessageDigest[nativeAlgo.length + bcAlgo.length];
            String[] algoNames = new String[]{"MD5 (unreliable)", "SHA-1 (unreliable)", "SHA-256", "SHA-512", "SHA3-256", "SHA3-512"};
            for (int i = 0; i < nativeAlgo.length; ++i) {
                messageDigests[i] = MessageDigest.getInstance(nativeAlgo[i]);
            }
            for (int i = 0; i < bcAlgo.length; ++i) {
                messageDigests[nativeAlgo.length + i] = MessageDigest.getInstance(bcAlgo[i], BouncyCastleProvider.PROVIDER_NAME);
            }
            CRC32 crc32 = new CRC32();
            try (InputStream is = path.openInputStream()) {
                byte[] buffer = new byte[IoUtils.DEFAULT_BUFFER_SIZE];
                int length;
                while ((length = is.read(buffer)) != -1) {
                    for (MessageDigest messageDigest : messageDigests) {
                        messageDigest.update(buffer, 0, length);
                    }
                    crc32.update(buffer, 0, length);
                }
            }
            Map<String, String> checksums = new LinkedHashMap<>(messageDigests.length + 1);
            checksums.put("CRC32 (insecure)", HexEncoding.encodeToString(DigestUtils.longToBytes(crc32.getValue()), false));
            for (int i = 0; i < messageDigests.length; ++i) {
                checksums.put(algoNames[i], HexEncoding.encodeToString(messageDigests[i].digest(), false));
            }
            return checksums;
        }
    }
}
