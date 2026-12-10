package com.beemdevelopment.aegis.ui.views;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.ItemTouchHelperAdapter;
import com.beemdevelopment.aegis.util.CollectionUtils;
import com.beemdevelopment.aegis.vault.VaultGroup;

import java.util.ArrayList;
import java.util.UUID;

public class GroupAdapter extends RecyclerView.Adapter<GroupHolder> implements ItemTouchHelperAdapter {
    private final GroupAdapter.Listener _listener;
    private final ArrayList<VaultGroup> _groups;

    public GroupAdapter(GroupAdapter.Listener listener) {
        _listener = listener;
        _groups = new ArrayList<>();
    }

    public void addGroup(VaultGroup group) {
        _groups.add(group);

        int position = getItemCount() - 1;
        if (position == 0) {
            notifyDataSetChanged();
        } else {
            notifyItemInserted(position);
            // The previous last row now needs its divider
            notifyItemChanged(position - 1);
        }
    }

    public ArrayList<VaultGroup> getGroups() {
        return _groups;
    }

    public boolean hasGroupNamed(String name) {
        for (VaultGroup group : _groups) {
            if (group.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    public void replaceGroup(UUID uuid, VaultGroup newGroup) {
        VaultGroup oldGroup = getGroupByUUID(uuid);
        int position = _groups.indexOf(oldGroup);
        _groups.set(position, newGroup);
        notifyItemChanged(position);
    }

    public void removeGroup(VaultGroup group) {
        int position = _groups.indexOf(group);
        if (position < 0) {
            return;
        }
        _groups.remove(position);
        notifyItemRemoved(position);
        if (position > 0 && position == _groups.size()) {
            // The new last row must not show a divider
            notifyItemChanged(position - 1);
        }
    }

    @NonNull
    @Override
    public GroupHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.card_group, parent, false);
        return new GroupHolder(view);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(@NonNull GroupHolder holder, int position) {
        VaultGroup group = _groups.get(position);
        holder.setData(group, _listener.getEntryCount(group), position == _groups.size() - 1);
        holder.setOnRowClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                _listener.onGroupClick(_groups.get(pos));
            }
        });
        holder.getDragHandle().setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                _listener.onStartDrag(holder);
            }
            return false;
        });
    }

    @Override
    public void onItemMove(int firstPosition, int secondPosition) {
        CollectionUtils.move(_groups, firstPosition, secondPosition);
        notifyItemMoved(firstPosition, secondPosition);
    }

    @Override
    public void onItemDismiss(int position) { }

    @Override
    public void onItemDrop(int position) { }

    /**
     * Rebinds all rows so that the dividers match the order after a drag.
     */
    @SuppressLint("NotifyDataSetChanged")
    public void refreshDividers() {
        notifyItemRangeChanged(0, getItemCount());
    }

    private VaultGroup getGroupByUUID(UUID uuid) {
        for (VaultGroup group : _groups) {
            if (group.getUUID().equals(uuid)) {
                return group;
            }
        }
        return null;
    }

    @Override
    public int getItemCount() {
        return _groups.size();
    }

    public interface Listener {
        void onGroupClick(VaultGroup group);
        void onStartDrag(RecyclerView.ViewHolder holder);
        int getEntryCount(VaultGroup group);
    }
}
