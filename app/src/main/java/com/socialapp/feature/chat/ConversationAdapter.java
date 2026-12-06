package com.socialapp.feature.chat;

import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.socialapp.core.network.dto.ConversationResource;
import com.socialapp.core.network.dto.MessageResource;
import com.socialapp.core.network.dto.UserResource;
import com.socialapp.core.util.DateTimeUtils;
import com.socialapp.databinding.ItemConversationBinding;

import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

public final class ConversationAdapter
        extends ListAdapter<ConversationResource, ConversationAdapter.ConversationViewHolder> {

    public interface OnConversationClickListener {
        void onConversationClick(@NonNull ConversationResource conversation);
    }

    private final OnConversationClickListener clickListener;
    private int currentUserId = -1;
    private Set<Integer> onlineUserIds = Collections.emptySet();

    public ConversationAdapter(@NonNull OnConversationClickListener clickListener) {
        super(DIFF_CALLBACK);
        this.clickListener = clickListener;
    }

    public void setCurrentUserId(int currentUserId) {
        if (this.currentUserId != currentUserId) {
            this.currentUserId = currentUserId;
            notifyDataSetChanged();
        }
    }

    public void setOnlineUserIds(@NonNull Set<Integer> ids) {
        this.onlineUserIds = new HashSet<>(ids);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ConversationViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemConversationBinding binding = ItemConversationBinding.inflate(
                LayoutInflater.from(parent.getContext()),
                parent,
                false
        );
        return new ConversationViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ConversationViewHolder holder, int position) {
        ConversationResource item = getItem(position);
        UserResource peer = item.user;
        String peerName = peer != null && peer.name != null ? peer.name : "Người dùng";
        holder.binding.tvName.setText(peerName);
        holder.binding.ivAvatar.loadAvatar(peer != null ? peer.getAvatarUrl() : null);

        boolean isOnline = peer != null && onlineUserIds.contains(peer.id);
        holder.binding.viewOnlineDot.setVisibility(isOnline ? View.VISIBLE : View.GONE);

        MessageResource last = item.lastMessage;
        holder.binding.tvLastMessage.setText(ChatPreviewFormatter.formatLastMessage(last, currentUserId));
        holder.binding.tvTime.setText(
                last != null && last.createdAt != null
                        ? DateTimeUtils.formatRelativeTime(last.createdAt)
                        : ""
        );

        boolean unread = ChatRepository.isUnread(item, currentUserId);
        holder.binding.viewUnreadDot.setVisibility(unread ? View.VISIBLE : View.GONE);
        holder.binding.tvLastMessage.setTypeface(null, unread ? Typeface.BOLD : Typeface.NORMAL);
        holder.binding.tvLastMessage.setTextColor(unread ? 0xFF17212B : 0xFF64748B);

        holder.itemView.setOnClickListener(v -> clickListener.onConversationClick(item));
    }

    public static final class ConversationViewHolder extends RecyclerView.ViewHolder {
        final ItemConversationBinding binding;

        ConversationViewHolder(@NonNull ItemConversationBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    private static final DiffUtil.ItemCallback<ConversationResource> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<ConversationResource>() {
                @Override
                public boolean areItemsTheSame(@NonNull ConversationResource oldItem,
                                               @NonNull ConversationResource newItem) {
                    return oldItem.conversationId == newItem.conversationId;
                }

                @Override
                public boolean areContentsTheSame(@NonNull ConversationResource oldItem,
                                                  @NonNull ConversationResource newItem) {
                    int oldMsgId = oldItem.lastMessage != null ? oldItem.lastMessage.id : -1;
                    int newMsgId = newItem.lastMessage != null ? newItem.lastMessage.id : -1;
                    String oldContent = oldItem.lastMessage != null ? oldItem.lastMessage.content : null;
                    String newContent = newItem.lastMessage != null ? newItem.lastMessage.content : null;
                    String oldName = oldItem.user != null ? oldItem.user.name : null;
                    String newName = newItem.user != null ? newItem.user.name : null;
                    return oldMsgId == newMsgId
                            && Objects.equals(oldContent, newContent)
                            && Objects.equals(oldName, newName)
                            && Objects.equals(oldItem.lastReadMessageId, newItem.lastReadMessageId);
                }
            };
}
