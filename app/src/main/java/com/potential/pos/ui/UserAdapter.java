package com.potential.pos.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.potential.pos.R;
import com.potential.pos.databinding.ItemUserRowBinding;
import com.potential.pos.model.User;

import java.util.ArrayList;
import java.util.List;

public class UserAdapter extends RecyclerView.Adapter<UserAdapter.VH> {

    public interface OnUserTapped {
        void onUserTapped(User user);
    }

    private final List<User> items = new ArrayList<>();
    private final OnUserTapped listener;

    public UserAdapter(OnUserTapped listener) {
        this.listener = listener;
    }

    public void submit(List<User> users) {
        items.clear();
        items.addAll(users);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemUserRowBinding b = ItemUserRowBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new VH(b);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        User user = items.get(position);
        Context context = holder.b.getRoot().getContext();

        holder.b.rowName.setText(user.displayName);
        String roleLabel = context.getString(
                user.role == User.Role.OWNER ? R.string.user_role_owner : R.string.user_role_staff);
        holder.b.rowMeta.setText(context.getString(R.string.user_row_meta, user.username, roleLabel));

        holder.b.rowInactiveBadge.setVisibility(user.active ? View.GONE : View.VISIBLE);
        holder.b.getRoot().setAlpha(user.active ? 1f : 0.45f);
        holder.b.getRoot().setOnClickListener(v -> listener.onUserTapped(user));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemUserRowBinding b;

        VH(ItemUserRowBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
