package com.socialapp.core.network.dto;

import com.google.gson.annotations.SerializedName;

public class ChatPageMeta {
    @SerializedName("current_page")
    public int currentPage;

    @SerializedName("per_page")
    public int perPage;

    @SerializedName("total")
    public int total;

    @SerializedName("last_page")
    public int lastPage;

    @SerializedName("has_more")
    public boolean hasMore;
}
