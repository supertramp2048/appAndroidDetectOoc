package com.socialapp.core.di;

import android.content.Context;

import androidx.annotation.NonNull;

import com.socialapp.BuildConfig;
import com.socialapp.core.network.AuthInterceptor;
import com.socialapp.core.network.FactCheckApiService;
import com.socialapp.core.network.HmacSigningInterceptor;
import com.socialapp.core.network.SocialAppApiService;
import com.socialapp.core.network.TokenAuthenticator;
import com.socialapp.core.prefetch.PrefetchCache;
import com.socialapp.core.prefetch.PrefetchEngine;
import com.socialapp.core.realtime.PusherManager;
import com.socialapp.core.security.DeviceIdProvider;
import com.socialapp.core.security.HmacClockSync;
import com.socialapp.core.security.KeystoreHelper;
import com.socialapp.core.security.deeplink.DeepLinkSecurityValidator;
import com.socialapp.core.security.exif.ImageSanitizer;
import com.socialapp.core.security.moderation.ContentModerationPipeline;
import com.socialapp.core.session.SessionManager;
import com.socialapp.core.ui.blocks.adapter.BlockWarmupEngine;
import com.socialapp.core.ui.blocks.adapter.UnifiedBlockViewPool;
import com.socialapp.core.ui.blocks.editor.EditorWebViewPool;
import com.socialapp.core.ui.blocks.layout.BlockLayoutCache;
import com.socialapp.core.ui.blocks.layout.BlockPrecomputer;
import com.socialapp.core.ui.blocks.layout.TextPaintRegistry;
import com.socialapp.core.ui.blocks.parser.ArticleAstCache;
import com.socialapp.feature.chat.ChatRepository;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class AppContainer {

    private final Context applicationContext;
    private final KeystoreHelper keystoreHelper;
    private final DeviceIdProvider deviceIdProvider;
    private final DeepLinkSecurityValidator deepLinkSecurityValidator;
    private final ContentModerationPipeline contentModerationPipeline;
    private final ImageSanitizer imageSanitizer;
    private final SessionManager sessionManager;
    private final HmacClockSync hmacClockSync;
    private final PrefetchCache prefetchCache;
    private final PrefetchEngine prefetchEngine;

    // Pillar 4.1 Unified Block Rendering singletons
    private final TextPaintRegistry textPaintRegistry;
    private final BlockLayoutCache blockLayoutCache;
    private final BlockPrecomputer blockPrecomputer;
    private final UnifiedBlockViewPool unifiedBlockViewPool;
    private final BlockWarmupEngine blockWarmupEngine;
    private final ArticleAstCache articleAstCache;
    private final EditorWebViewPool editorWebViewPool;

    private final OkHttpClient socialAppOkHttpClient;
    private final OkHttpClient factCheckOkHttpClient;

    private final Retrofit socialAppRetrofit;
    private final Retrofit factCheckRetrofit;

    private final SocialAppApiService socialAppApiService;
    private final FactCheckApiService factCheckApiService;

    private final PusherManager pusherManager;
    private final ChatRepository chatRepository;

    public AppContainer(@NonNull Context context) {
        this.applicationContext = context.getApplicationContext();

        this.keystoreHelper = new KeystoreHelper(this.applicationContext);
        this.deviceIdProvider = new DeviceIdProvider(this.applicationContext, this.keystoreHelper);
        this.deepLinkSecurityValidator = new DeepLinkSecurityValidator(extractHost(BuildConfig.BASE_URL));
        this.contentModerationPipeline = new ContentModerationPipeline();
        this.imageSanitizer = new ImageSanitizer();
        this.sessionManager = new SessionManager(this.applicationContext, this.keystoreHelper);
        this.hmacClockSync = new HmacClockSync();
        this.prefetchCache = new PrefetchCache();
        this.prefetchEngine = new PrefetchEngine(this.applicationContext, this.prefetchCache);

        this.textPaintRegistry = new TextPaintRegistry();
        this.blockLayoutCache = new BlockLayoutCache();
        this.blockPrecomputer = new BlockPrecomputer(this.textPaintRegistry, this.blockLayoutCache);
        this.unifiedBlockViewPool = new UnifiedBlockViewPool();
        this.blockWarmupEngine = new BlockWarmupEngine(this.blockPrecomputer, this.unifiedBlockViewPool);
        this.articleAstCache = new ArticleAstCache();
        this.editorWebViewPool = new EditorWebViewPool(this.applicationContext);

        String baseUrl = BuildConfig.BASE_URL.endsWith("/") ? BuildConfig.BASE_URL : BuildConfig.BASE_URL + "/";

        HmacSigningInterceptor hmacSigningInterceptor = new HmacSigningInterceptor(
                this.sessionManager,
                BuildConfig.HMAC_APP_KEY,
                this.hmacClockSync
        );

        this.socialAppOkHttpClient = new OkHttpClient.Builder()
                .addInterceptor(new AuthInterceptor(this.sessionManager, this.deviceIdProvider))
                .addInterceptor(hmacSigningInterceptor)
                .authenticator(new TokenAuthenticator(
                        this.sessionManager,
                        this.deviceIdProvider,
                        baseUrl,
                        hmacSigningInterceptor
                ))
                .connectTimeout(60, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build();

        this.factCheckOkHttpClient = new OkHttpClient.Builder()
                .connectTimeout(60, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build();

        this.socialAppRetrofit = new Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(this.socialAppOkHttpClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build();

        this.factCheckRetrofit = new Retrofit.Builder()
                .baseUrl(BuildConfig.FACTCHECK_BASE_URL.endsWith("/")
                        ? BuildConfig.FACTCHECK_BASE_URL
                        : BuildConfig.FACTCHECK_BASE_URL + "/")
                .client(this.factCheckOkHttpClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build();

        this.socialAppApiService = this.socialAppRetrofit.create(SocialAppApiService.class);
        this.factCheckApiService = this.factCheckRetrofit.create(FactCheckApiService.class);
        this.prefetchEngine.attachApiService(this.socialAppApiService);

        this.pusherManager = new PusherManager(
                BuildConfig.PUSHER_APP_KEY,
                BuildConfig.PUSHER_APP_CLUSTER,
                BuildConfig.BASE_URL,
                this.sessionManager,
                this.socialAppOkHttpClient
        );
        this.chatRepository = new ChatRepository(
                this.socialAppApiService,
                this.sessionManager,
                this.pusherManager
        );
    }

    public Context getApplicationContext() {
        return applicationContext;
    }

    public KeystoreHelper getKeystoreHelper() {
        return keystoreHelper;
    }

    public DeviceIdProvider getDeviceIdProvider() {
        return deviceIdProvider;
    }

    @NonNull
    public DeepLinkSecurityValidator getDeepLinkSecurityValidator() {
        return deepLinkSecurityValidator;
    }

    @NonNull
    public ContentModerationPipeline getContentModerationPipeline() {
        return contentModerationPipeline;
    }

    @NonNull
    public ImageSanitizer getImageSanitizer() {
        return imageSanitizer;
    }

    @androidx.annotation.Nullable
    private static String extractHost(@NonNull String url) {
        try {
            return java.net.URI.create(url).getHost();
        } catch (Exception ignored) {
            return null;
        }
    }

    public SessionManager getSessionManager() {
        return sessionManager;
    }

    public SocialAppApiService getSocialAppApiService() {
        return socialAppApiService;
    }

    public FactCheckApiService getFactCheckApiService() {
        return factCheckApiService;
    }

    @NonNull
    public PrefetchCache getPrefetchCache() {
        return prefetchCache;
    }

    @NonNull
    public PrefetchEngine getPrefetchEngine() {
        return prefetchEngine;
    }

    @NonNull
    public PusherManager getPusherManager() {
        return pusherManager;
    }

    @NonNull
    public ChatRepository getChatRepository() {
        return chatRepository;
    }

    @NonNull
    public TextPaintRegistry getTextPaintRegistry() {
        return textPaintRegistry;
    }

    @NonNull
    public BlockLayoutCache getBlockLayoutCache() {
        return blockLayoutCache;
    }

    @NonNull
    public BlockPrecomputer getBlockPrecomputer() {
        return blockPrecomputer;
    }

    @NonNull
    public UnifiedBlockViewPool getUnifiedBlockViewPool() {
        return unifiedBlockViewPool;
    }

    @NonNull
    public BlockWarmupEngine getBlockWarmupEngine() {
        return blockWarmupEngine;
    }

    @NonNull
    public ArticleAstCache getArticleAstCache() {
        return articleAstCache;
    }

    @NonNull
    public EditorWebViewPool getEditorWebViewPool() {
        return editorWebViewPool;
    }
}
