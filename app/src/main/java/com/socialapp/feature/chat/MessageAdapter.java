package com.socialapp.feature.chat;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.socialapp.R;
import com.socialapp.core.network.dto.MessageResource;
import com.socialapp.core.util.DateTimeUtils;
import com.socialapp.databinding.ItemMessageIncomingBinding;
import com.socialapp.databinding.ItemMessageOutgoingBinding;

import java.util.Objects;

public final class MessageAdapter extends ListAdapter<MessageResource, MessageAdapter.MessageViewHolder> {

    private static final int TYPE_INCOMING = 1;
    private static final int TYPE_OUTGOING = 2;

    public interface OnImageClickListener {
        void onImageClick(@NonNull String imageUrl);
    }

    private final int currentUserId;
    private final OnImageClickListener imageClickListener;

    public MessageAdapter(int currentUserId, @NonNull OnImageClickListener imageClickListener) {
        super(DIFF_CALLBACK);
        this.currentUserId = currentUserId;
        this.imageClickListener = imageClickListener;
    }

    @Override
    public int getItemViewType(int position) {
        MessageResource msg = getItem(position);
        return (currentUserId > 0 && msg.senderId == currentUserId) ? TYPE_OUTGOING : TYPE_INCOMING;
    }

    @NonNull
    @Override
    public MessageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_OUTGOING) {
            ItemMessageOutgoingBinding b = ItemMessageOutgoingBinding.inflate(inflater, parent, false);
            return new MessageViewHolder(b.getRoot(), b.tvMessageBody, b.ivMessageImage, b.tvMessageTime);
        } else {
            ItemMessageIncomingBinding b = ItemMessageIncomingBinding.inflate(inflater, parent, false);
            return new MessageViewHolder(b.getRoot(), b.tvMessageBody, b.ivMessageImage, b.tvMessageTime);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull MessageViewHolder holder, int position) {
        MessageResource msg = getItem(position);

        String content = msg.content != null ? msg.content.trim() : "";
        if (content.isEmpty()) {
            holder.bodyView.setVisibility(View.GONE);
        } else {
            holder.bodyView.setVisibility(View.VISIBLE);
            holder.bodyView.setText(msg.content);
        }

        if (msg.imageUrl != null && !msg.imageUrl.trim().isEmpty()) {
            holder.imageView.setVisibility(View.VISIBLE);
            Glide.with(holder.imageView)
                    .load(msg.imageUrl)
                    .placeholder(R.color.app_surface_variant)
                    .centerCrop()
                    .into(holder.imageView);
            final String url = msg.imageUrl;
            holder.imageView.setOnClickListener(v -> imageClickListener.onImageClick(url));
        } else {
            holder.imageView.setVisibility(View.GONE);
            holder.imageView.setOnClickListener(null);
        }

        holder.timeView.setText(
                msg.createdAt != null ? DateTimeUtils.formatRelativeTime(msg.createdAt) : ""
        );
    }

    public static final class MessageViewHolder extends RecyclerView.ViewHolder {
        final TextView bodyView;
        final ImageView imageView;
        final TextView timeView;

        MessageViewHolder(
                @NonNull View root,
                @NonNull TextView bodyView,
                @NonNull ImageView imageView,
                @NonNull TextView timeView
        ) {
            super(root);
            this.bodyView = bodyView;
            this.imageView = imageView;
            this.timeView = timeView;
        }
    }

    private static final DiffUtil.ItemCallback<MessageResource> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<MessageResource>() {
                @Override
                public boolean areItemsTheSame(@NonNull MessageResource oldItem,
                                               @NonNull MessageResource newItem) {
                    return oldItem.id == newItem.id;
                }

                @Override
                public boolean areContentsTheSame(@NonNull MessageResource oldItem,
                                                  @NonNull MessageResource newItem) {
                    return oldItem.id == newItem.id
                            && Objects.equals(oldItem.content, newItem.content)
                            && Objects.equals(oldItem.imageUrl, newItem.imageUrl)
                            && Objects.equals(oldItem.createdAt, newItem.createdAt);
                }
            };
}
