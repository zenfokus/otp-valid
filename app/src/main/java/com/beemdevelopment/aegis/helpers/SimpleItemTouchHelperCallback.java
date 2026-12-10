package com.beemdevelopment.aegis.helpers;

import static androidx.recyclerview.widget.RecyclerView.NO_POSITION;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.ui.views.EntryAdapter;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.shape.CornerFamily;
import com.beemdevelopment.aegis.vault.VaultEntry;

public class SimpleItemTouchHelperCallback extends ItemTouchHelper.Callback {

    private VaultEntry _selectedEntry;

    private final EntryAdapter _adapter;
    private boolean _positionChanged = false;
    private boolean _isLongPressDragEnabled = true;
    private int _dragFlags = ItemTouchHelper.UP | ItemTouchHelper.DOWN;
    // OTP Valid: swipe right to pin, swipe left for edit/move (list mode only)
    private boolean _swipeEnabled = false;
    private final Paint _swipePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SimpleItemTouchHelperCallback(EntryAdapter adapter) {
        _adapter = adapter;
    }

    @Override
    public boolean isLongPressDragEnabled() {
        return _isLongPressDragEnabled;
    }

    public void setIsLongPressDragEnabled(boolean enabled) {
        _isLongPressDragEnabled = enabled;
    }

    public void setSelectedEntry(VaultEntry entry) {
        if (entry == null) {
            _selectedEntry = null;
            return;
        }

        if (!entry.isFavorite()) {
            _selectedEntry = entry;
        }
    }

    @Override
    public boolean isItemViewSwipeEnabled() {
        return _swipeEnabled;
    }

    public void setSwipeEnabled(boolean enabled) {
        _swipeEnabled = enabled;
    }

    @Override
    public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder viewHolder) {
        return 0.3f;
    }

    public void setDragFlags(int dragFlags) {
        _dragFlags = dragFlags;
    }

    @Override
    public int getMovementFlags(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
        // It's not clear when this can happen, but sometimes the ViewHolder
        // that's passed to this function has a position of -1, leading
        // to a crash down the line.
        int position = viewHolder.getBindingAdapterPosition();
        if (position == NO_POSITION) {
            return 0;
        }

        EntryAdapter adapter = (EntryAdapter) recyclerView.getAdapter();
        if (adapter == null) {
            return 0;
        }

        int swipeFlags = 0;
        if (_swipeEnabled && adapter.getEntryAtPosition(position) != null && !adapter.isSelectionActive()) {
            swipeFlags = ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT;
        }

        // OTP Valid: only the selected entry can be dragged. Rows without an entry (folder links,
        // the add row) are never dragged, even when no entry is selected, and neither are entries
        // outside of the selection mode, where a long press opens the account sheet instead.
        VaultEntry entry = adapter.getEntryAtPosition(position);
        if (adapter.isPositionFooter(position)
                || adapter.isPositionErrorCard(position)
                || adapter.isPositionFolderHeader(position)
                || entry == null
                || entry != _selectedEntry
                || !adapter.isSelectionActive()
                || !isLongPressDragEnabled()) {
            return makeMovementFlags(0, swipeFlags);
        }

        return makeMovementFlags(_dragFlags, swipeFlags);
    }

    @Override
    public boolean onMove(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder,
                          RecyclerView.ViewHolder target) {
        int firstPosition = viewHolder.getLayoutPosition();
        int secondPosition = target.getBindingAdapterPosition();

        // Favorites can't be moved, and in the folder view, entries can only be moved within their folder
        if (!_adapter.canMoveEntry(firstPosition, secondPosition)) {
            return false;
        }

        _adapter.onItemMove(firstPosition, secondPosition);
        _positionChanged = true;
        return true;
    }

    @Override
    public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
        _adapter.onItemSwiped(viewHolder.getBindingAdapterPosition(), direction == ItemTouchHelper.RIGHT);
    }

    @Override
    public void onChildDraw(@NonNull Canvas c, @NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder,
                            float dX, float dY, int actionState, boolean isCurrentlyActive) {
        if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && dX != 0) {
            drawSwipeBackground(c, viewHolder.itemView, dX);
        }

        super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive);
    }

    /**
     * Draws the action that a swipe will trigger behind the row: pin when swiping
     * right, edit/move when swiping left.
     */
    private void drawSwipeBackground(Canvas c, View itemView, float dX) {
        Context context = itemView.getContext();
        boolean right = dX > 0;

        _swipePaint.setColor(MaterialColors.getColor(itemView, com.google.android.material.R.attr.colorPrimaryContainer));
        float left = right ? itemView.getLeft() : itemView.getRight() + dX;
        float rightEdge = right ? itemView.getLeft() + dX : itemView.getRight();
        c.drawRect(left, itemView.getTop(), rightEdge, itemView.getBottom(), _swipePaint);

        Drawable icon = ContextCompat.getDrawable(context, right ? R.drawable.ic_otp_pin : R.drawable.ic_outline_edit_24);
        if (icon == null) {
            return;
        }

        int size = MetricsHelper.convertDpToPixels(context, 20);
        int margin = MetricsHelper.convertDpToPixels(context, 24);
        int top = itemView.getTop() + (itemView.getHeight() - size) / 2;
        int iconLeft = right ? itemView.getLeft() + margin : itemView.getRight() - margin - size;
        icon = icon.mutate();
        icon.setTint(MaterialColors.getColor(itemView, com.google.android.material.R.attr.colorOnPrimaryContainer));
        icon.setBounds(iconLeft, top, iconLeft + size, top + size);
        if (Math.abs(dX) > margin + size) {
            icon.draw(c);
        }
    }

    @Override
    public void onSelectedChanged(@Nullable RecyclerView.ViewHolder viewHolder, int actionState) {
        super.onSelectedChanged(viewHolder, actionState);

        // OTP Valid: a row that is lifted out of its rounded group is drawn as a rounded card
        if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null
                && viewHolder.itemView instanceof MaterialCardView) {
            MaterialCardView card = (MaterialCardView) viewHolder.itemView;
            float radius = MetricsHelper.convertDpToPixels(card.getContext(), 14);
            card.setShapeAppearanceModel(card.getShapeAppearanceModel().toBuilder()
                    .setAllCorners(CornerFamily.ROUNDED, radius)
                    .build());
        }
    }

    @Override
    public void clearView(RecyclerView recyclerView, RecyclerView.ViewHolder viewHolder) {
        super.clearView(recyclerView, viewHolder);

        // OTP Valid: give the row the corners of its place in the group again
        recyclerView.invalidateItemDecorations();

        if (_positionChanged) {
            _adapter.onItemDrop(viewHolder.getBindingAdapterPosition());
            _positionChanged = false;
            _adapter.refresh(false);
        }
    }
}
