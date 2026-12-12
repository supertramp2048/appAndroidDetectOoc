package com.socialapp.core.security;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.socialapp.BuildConfig;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public class InvisibleCaptchaBottomSheet extends BottomSheetDialogFragment {

    private static final AtomicReference<String> PENDING_TOKEN = new AtomicReference<>(null);

    public interface CaptchaCallback {
        void onTokenVerified(@NonNull String captchaToken);

        void onFailed(@NonNull String error);
    }

    @Nullable
    private CaptchaCallback callback;

    public void setCaptchaCallback(@Nullable CaptchaCallback callback) {
        this.callback = callback;
    }

    public static void setPendingToken(@Nullable String token) {
        PENDING_TOKEN.set(token);
    }

    @Nullable
    public static String consumePendingToken() {
        return PENDING_TOKEN.getAndSet(null);
    }

    public static void showAndRetry(
            @NonNull FragmentManager fragmentManager,
            @NonNull Runnable retryAction,
            @Nullable Consumer<String> onError
    ) {
        if (fragmentManager.isStateSaved()
                || fragmentManager.findFragmentByTag("InvisibleCaptchaBottomSheet") != null) {
            return;
        }
        InvisibleCaptchaBottomSheet sheet = new InvisibleCaptchaBottomSheet();
        sheet.setCaptchaCallback(new CaptchaCallback() {
            @Override
            public void onTokenVerified(@NonNull String captchaToken) {
                retryAction.run();
            }

            @Override
            public void onFailed(@NonNull String error) {
                if (onError != null) {
                    onError.accept(error);
                }
            }
        });
        sheet.show(fragmentManager, "InvisibleCaptchaBottomSheet");
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(requireContext());
        title.setText("Đang xác minh bảo mật...");
        title.setTextSize(16f);
        root.addView(title);

        ProgressBar progress = new ProgressBar(requireContext());
        root.addView(progress);

        WebView webView = new WebView(requireContext());
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
            }
        });
        webView.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void onTokenReceived(String token) {
                if (getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    PENDING_TOKEN.set(token);
                    if (callback != null && token != null) {
                        callback.onTokenVerified(token);
                    }
                    dismissAllowingStateLoss();
                });
            }

            @JavascriptInterface
            public void onError(String error) {
                if (getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    if (callback != null) {
                        callback.onFailed(error != null ? error : "CAPTCHA error");
                    }
                    dismissAllowingStateLoss();
                });
            }
        }, "AndroidCaptchaBridge");

        String baseUrl = BuildConfig.BASE_URL.endsWith("/") ? BuildConfig.BASE_URL : BuildConfig.BASE_URL + "/";
        webView.loadUrl(baseUrl + "captcha/turnstile-mobile");
        root.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (220 * getResources().getDisplayMetrics().density)
        ));

        return root;
    }
}
