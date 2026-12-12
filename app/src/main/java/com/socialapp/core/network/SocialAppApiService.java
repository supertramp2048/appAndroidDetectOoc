package com.socialapp.core.network;

import com.socialapp.core.network.dto.AdvertisementResource;
import com.socialapp.core.network.dto.AuthResponse;
import com.socialapp.core.network.dto.CategoryListResponse;
import com.socialapp.core.network.dto.CategoryResource;
import com.socialapp.core.network.dto.CommentListResponse;
import com.socialapp.core.network.dto.CommentSingleResponse;
import com.socialapp.core.network.dto.ConversationListResponse;
import com.socialapp.core.network.dto.LoginRequest;
import com.socialapp.core.network.dto.MessageListResponse;
import com.socialapp.core.network.dto.MessageResource;
import com.socialapp.core.network.dto.PostDetailResponse;
import com.socialapp.core.network.dto.PostListResponse;
import com.socialapp.core.network.dto.ProfileDetailResponse;
import com.socialapp.core.network.dto.ProfileResource;
import com.socialapp.core.network.dto.RefreshTokenRequest;
import com.socialapp.core.network.dto.RegisterRequest;
import com.socialapp.core.network.dto.ReportRequest;
import com.socialapp.core.network.dto.SendMessageRequest;
import com.socialapp.core.network.dto.SettingResource;
import com.socialapp.core.network.dto.TwoFactorCodeRequest;
import com.socialapp.core.network.dto.TwoFactorConfirmResponse;
import com.socialapp.core.network.dto.TwoFactorDisableRequest;
import com.socialapp.core.network.dto.TwoFactorDisableResponse;
import com.socialapp.core.network.dto.TwoFactorPasswordRequest;
import com.socialapp.core.network.dto.TwoFactorRecoveryCodesResponse;
import com.socialapp.core.network.dto.TwoFactorSetupResponse;
import com.socialapp.core.network.dto.TwoFactorStatusResponse;
import com.socialapp.core.network.dto.TypingRequest;
import com.socialapp.core.network.dto.UpdateReadMessageRequest;
import com.socialapp.core.network.dto.UpdateReadResponse;
import com.socialapp.core.network.dto.UserDetailResponse;
import com.socialapp.core.network.dto.UserResource;
import com.socialapp.core.network.dto.UserSearchResponse;
import com.socialapp.core.network.dto.VerifyTwoFactorRequest;
import com.socialapp.core.network.dto.VoteResponse;

import java.util.List;
import java.util.Map;

import okhttp3.MultipartBody;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.HTTP;
import retrofit2.http.Multipart;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Part;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface SocialAppApiService {

    // Auth
    @POST("api/register")
    Call<AuthResponse> register(@Body RegisterRequest request);

    @POST("api/login")
    Call<AuthResponse> login(@Body LoginRequest request);

    @POST("api/logout")
    Call<ResponseBody> logout();

    @POST("api/auth/refresh")
    Call<AuthResponse> refreshToken(@Body RefreshTokenRequest request);

    @POST("api/email/otp/send")
    Call<ResponseBody> sendEmailOtp();

    @POST("api/email/otp/verify")
    Call<AuthResponse> verifyEmailOtp(@Body Map<String, String> body);

    @GET("api/user")
    Call<UserResource> getCurrentUser();

    @POST("api/forgot-password")
    Call<ResponseBody> forgotPassword(@Body Map<String, String> body);

    @POST("api/reset-password")
    Call<ResponseBody> resetPassword(@Body Map<String, String> body);

    @POST("api/email/verification-notification")
    Call<ResponseBody> sendEmailVerification();

    // Two-Factor Authentication (TOTP + Recovery Codes)
    @POST("api/login/2fa-verify")
    Call<AuthResponse> verifyTwoFactorLogin(@Body VerifyTwoFactorRequest request);

    @GET("api/2fa/status")
    Call<TwoFactorStatusResponse> getTwoFactorStatus();

    @POST("api/2fa/setup")
    Call<TwoFactorSetupResponse> setupTwoFactor(@Body TwoFactorPasswordRequest request);

    @POST("api/2fa/confirm")
    Call<TwoFactorConfirmResponse> confirmTwoFactor(@Body TwoFactorCodeRequest request);

    @POST("api/2fa/disable")
    Call<TwoFactorDisableResponse> disableTwoFactor(@Body TwoFactorDisableRequest request);

    @POST("api/2fa/recovery-codes/regenerate")
    Call<TwoFactorRecoveryCodesResponse> regenerateRecoveryCodes(@Body TwoFactorPasswordRequest request);

    // Categories
    @GET("api/categories")
    Call<CategoryListResponse> getCategories();

    // Posts
    @GET("api/posts")
    Call<PostListResponse> getPosts(
            @Query("page") Integer page,
            @Query("limit") Integer limit,
            @Query("sort") String sort,
            @Query("category") String category,
            @Query("q") String query,
            @Query("user_id") Integer userId,
            @Query("feed") String feed
    );

    @GET("api/posts/{id}")
    Call<PostDetailResponse> getPostDetail(@Path("id") int postId);

    @POST("api/posts")
    Call<PostDetailResponse> createPost(@Body Map<String, Object> body);

    @PUT("api/posts/{id}")
    Call<PostDetailResponse> updatePost(@Path("id") int postId, @Body Map<String, Object> body);

    @DELETE("api/posts/{id}")
    Call<ResponseBody> deletePost(@Path("id") int postId);

    @POST("api/posts/{id}/upvote")
    Call<VoteResponse> upvotePost(@Path("id") int postId);

    @POST("api/posts/{id}/downvote")
    Call<VoteResponse> downvotePost(@Path("id") int postId);

    @POST("api/posts/{id}/report")
    Call<ResponseBody> reportPost(@Path("id") int postId, @Body ReportRequest request);

    // Comments
    @GET("api/posts/{id}/comments")
    Call<CommentListResponse> getComments(@Path("id") int postId, @Query("page") Integer page, @Query("limit") Integer limit);

    @GET("api/comments/{id}/replies")
    Call<CommentListResponse> getCommentReplies(@Path("id") int commentId, @Query("page") Integer page);

    @POST("api/comments")
    Call<CommentSingleResponse> createComment(@Body Map<String, Object> body);

    @PATCH("api/comments/{id}")
    Call<CommentSingleResponse> updateComment(@Path("id") int commentId, @Body Map<String, String> body);

    @DELETE("api/comments/{id}")
    Call<ResponseBody> deleteComment(@Path("id") int commentId);

    @POST("api/comments/{id}/report")
    Call<ResponseBody> reportComment(@Path("id") int commentId, @Body ReportRequest request);

    // Profiles & Users
    @GET("api/profiles/{user}")
    Call<ProfileDetailResponse> getProfile(@Path("user") int userId);

    @GET("api/profiles/{user}/followers")
    Call<UserSearchResponse> getFollowers(@Path("user") int userId, @Query("page") Integer page);

    @GET("api/profiles/{user}/following")
    Call<UserSearchResponse> getFollowing(@Path("user") int userId, @Query("page") Integer page);

    @GET("api/users/search")
    Call<UserSearchResponse> searchUsers(@Query("q") String query, @Query("limit") Integer limit);

    @POST("api/users/{user}/follow")
    Call<ProfileDetailResponse> toggleFollow(@Path("user") int userId);

    @POST("api/users/{user}/report")
    Call<ResponseBody> reportUser(@Path("user") int userId, @Body ReportRequest request);

    // Settings
    @PATCH("api/profile/details")
    Call<UserDetailResponse> updateProfileDetails(@Body Map<String, String> body);

    @PATCH("api/profile/password")
    Call<ResponseBody> updatePassword(@Body Map<String, String> body);

    @Multipart
    @POST("api/user/avatar")
    Call<UserDetailResponse> updateAvatar(@Part MultipartBody.Part avatar);

    @Multipart
    @POST("api/user/cover-photo")
    Call<UserDetailResponse> updateCoverPhoto(@Part MultipartBody.Part cover);

    @HTTP(method = "DELETE", path = "api/profile/delete", hasBody = true)
    Call<ResponseBody> deleteAccount(@Body Map<String, String> body);

    // Ads & System Config
    @GET("api/advertisements")
    Call<List<AdvertisementResource>> getAdvertisements(@Query("position") String position);

    @GET("api/settings/logo")
    Call<Map<String, String>> getLogo();

    @GET("api/settings/background")
    Call<Map<String, String>> getBackground();

    @GET("api/settings/footer")
    Call<SettingResource> getFooter();

    // Media Upload
    @Multipart
    @POST("api/image-upload")
    Call<Map<String, String>> uploadImage(@Part MultipartBody.Part file);

    // Realtime Chat
    @GET("realtime/conversations")
    Call<ConversationListResponse> getConversations(
            @Query("page") Integer page,
            @Query("per_page") Integer perPage
    );

    @GET("realtime/messages/{receiverId}")
    Call<MessageListResponse> getMessages(
            @Path("receiverId") int receiverId,
            @Query("page") Integer page,
            @Query("per_page") Integer perPage
    );

    @POST("realtime/sendmessage")
    Call<MessageResource> sendMessage(@Body SendMessageRequest request);

    @POST("realtime/updateReadMessageForReceiver")
    Call<UpdateReadResponse> updateReadMessage(@Body UpdateReadMessageRequest request);

    @POST("realtime/chat/typing")
    Call<ResponseBody> sendTyping(@Body TypingRequest request);
}
