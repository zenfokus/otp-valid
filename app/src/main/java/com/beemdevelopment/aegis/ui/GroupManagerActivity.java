package com.beemdevelopment.aegis.ui;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.ActionMenuView;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.ui.dialogs.Dialogs;
import com.beemdevelopment.aegis.ui.dialogs.OptionsBottomSheet;
import com.beemdevelopment.aegis.ui.views.GroupAdapter;
import com.beemdevelopment.aegis.util.Cloner;
import com.beemdevelopment.aegis.helpers.ViewHelper;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class GroupManagerActivity extends AegisActivity implements GroupAdapter.Listener {
    private GroupAdapter _adapter;
    private HashSet<UUID> _removedGroups;
    private RecyclerView _groupsView;
    private View _emptyStateView;
    private View _groupsCard;
    private TextView _sectionLabel;
    private ItemTouchHelper _touchHelper;
    private BackPressHandler _backPressHandler;
    private boolean _hasChanges;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (abortIfOrphan(savedInstanceState)) {
            return;
        }
        setContentView(R.layout.activity_groups);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        ViewHelper.setupAppBarInsets(findViewById(R.id.app_bar_layout));
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
        }
        // OTP Valid: round grey back button, matching the button pill on the right
        toolbar.post(() -> {
            for (int i = 0; i < toolbar.getChildCount(); i++) {
                View child = toolbar.getChildAt(i);
                if (child instanceof ImageButton && ((ImageButton) child).getDrawable() == toolbar.getNavigationIcon()) {
                    child.setBackgroundResource(R.drawable.bg_header_circle);
                }
            }
        });
        _backPressHandler = new BackPressHandler();
        getOnBackPressedDispatcher().addCallback(this, _backPressHandler);

        _removedGroups = new HashSet<>();
        if (savedInstanceState != null) {
            List<String> removedGroups = savedInstanceState.getStringArrayList("removedGroups");
            if (removedGroups != null) {
                for (String uuid : removedGroups) {
                    _removedGroups.add(UUID.fromString(uuid));
                }
            }
        }

        _touchHelper = new ItemTouchHelper(new ItemTouchHelper.Callback() {
            @Override
            public int getMovementFlags(
                    @NonNull RecyclerView recyclerView,
                    @NonNull RecyclerView.ViewHolder viewHolder) {

                return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, ItemTouchHelper.LEFT);
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
                int draggedItemIndex = viewHolder.getBindingAdapterPosition();
                int targetIndex = target.getBindingAdapterPosition();

                _adapter.onItemMove(draggedItemIndex, targetIndex);
                // The order of the groups is also the order of the folders in the entry list
                setHasChanges();

                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                // Swipe left: ask before removing, put the row back in the meantime
                int position = viewHolder.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return;
                }
                _adapter.notifyItemChanged(position);
                onRemoveGroup(_adapter.getGroups().get(position));
            }

            @Override
            public void clearView(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder) {
                super.clearView(recyclerView, viewHolder);
                recyclerView.post(() -> _adapter.refreshDividers());
            }
        });

        _adapter = new GroupAdapter(this);
        _groupsView = findViewById(R.id.list_groups);
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        _groupsView.setLayoutManager(layoutManager);
        _groupsView.setAdapter(_adapter);
        _groupsView.setNestedScrollingEnabled(false);
        _touchHelper.attachToRecyclerView(_groupsView);

        for (VaultGroup group : _vaultManager.getVault().getGroups()) {
            if (!_removedGroups.contains(group.getUUID())) {
                _adapter.addGroup(group);
            }
        }

        _emptyStateView = findViewById(R.id.vEmptyList);
        _groupsCard = findViewById(R.id.groups_card);
        _sectionLabel = findViewById(R.id.groups_section_label);
        findViewById(R.id.add_group_row).setOnClickListener(v -> onAddGroup());
        updateEmptyState();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        ArrayList<String> removed = new ArrayList<>();
        for (UUID uuid : _removedGroups) {
            removed.add(uuid.toString());
        }

        outState.putStringArrayList("removedGroups", removed);
    }

    @Override
    public void onGroupClick(VaultGroup group) {
        new OptionsBottomSheet(this)
                .setTitle(group.getName())
                .addOption(R.drawable.ic_outline_edit_24, R.string.rename_group, () -> onEditGroup(group))
                .addDestructiveOption(R.drawable.ic_outline_delete_24, R.string.remove_group, () -> onRemoveGroup(group))
                .show();
    }

    @Override
    public void onStartDrag(RecyclerView.ViewHolder holder) {
        _touchHelper.startDrag(holder);
    }

    @Override
    public int getEntryCount(VaultGroup group) {
        int count = 0;
        for (VaultEntry entry : _vaultManager.getVault().getEntries()) {
            if (entry.getGroups().contains(group.getUUID())) {
                count++;
            }
        }
        return count;
    }

    private void onAddGroup() {
        Dialogs.showTextInputDialog(this, R.string.new_folder, R.string.group_name_hint, text -> {
            String name = new String(text).trim();
            if (name.isEmpty() || _adapter.hasGroupNamed(name)) {
                return;
            }

            _adapter.addGroup(new VaultGroup(name));
            setHasChanges();
            updateEmptyState();
        });
    }

    public void onEditGroup(VaultGroup group) {
        Dialogs.TextInputListener onEditGroup = text -> {
            String newGroupName = new String(text).trim();
            if (!newGroupName.isEmpty()) {
                VaultGroup newGroup = Cloner.clone(group);
                newGroup.setName(newGroupName);
                _adapter.replaceGroup(group.getUUID(), newGroup);
                setHasChanges();
            }
        };

        Dialogs.showTextInputDialog(GroupManagerActivity.this, R.string.rename_group, R.string.group_name_hint, onEditGroup, group.getName());
    }

    public void onRemoveGroup(VaultGroup group) {
        Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Aegis_AlertDialog_Warning)
                .setTitle(R.string.remove_group)
                .setMessage(R.string.remove_group_description)
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setPositiveButton(android.R.string.yes, (dialog, whichButton) -> {
                    _removedGroups.add(group.getUUID());
                    _adapter.removeGroup(group);
                    setHasChanges();
                    updateEmptyState();
                })
                .setNegativeButton(android.R.string.no, null)
                .create());
    }

    public void onRemoveUnusedGroups() {
        Dialogs.showSecureDialog(new MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Aegis_AlertDialog_Warning)
                .setTitle(R.string.remove_unused_groups)
                .setMessage(R.string.remove_unused_groups_description)
                .setIconAttribute(android.R.attr.alertDialogIcon)
                .setPositiveButton(android.R.string.yes, (dialog, whichButton) -> {
                    Set<VaultGroup> unusedGroups = new HashSet<>(_vaultManager.getVault().getGroups());
                    unusedGroups.removeAll(_vaultManager.getVault().getUsedGroups());

                    for (VaultGroup group : unusedGroups) {
                        _removedGroups.add(group.getUUID());
                        _adapter.removeGroup(group);
                    }
                    setHasChanges();
                    updateEmptyState();
                })
                .setNegativeButton(android.R.string.no, null)
                .create());
    }

    private void saveAndFinish() {
        if (!_removedGroups.isEmpty()) {
            for (UUID uuid : _removedGroups) {
                _vaultManager.getVault().removeGroup(uuid);
            }
        }

        _vaultManager.getVault().replaceGroups(_adapter.getGroups());
        saveAndBackupVault();

        finish();
    }

    private void discardAndFinish() {
        if (!_hasChanges) {
            finish();
            return;
        }

        Dialogs.showDiscardDialog(this,
                (dialog, which) -> saveAndFinish(),
                (dialog, which) -> finish());
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_groups, menu);

        // OTP Valid: put the toolbar buttons into one rounded pill, like on the main screen
        Toolbar toolbar = findViewById(R.id.toolbar);
        toolbar.post(() -> {
            for (int i = 0; i < toolbar.getChildCount(); i++) {
                View child = toolbar.getChildAt(i);
                if (child instanceof ActionMenuView) {
                    child.setBackgroundResource(R.drawable.bg_header_pill);
                }
            }
        });
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            discardAndFinish();
        } else if (itemId == R.id.action_save) {
            saveAndFinish();
        } else if (itemId == R.id.action_delete_unused_groups) {
            onRemoveUnusedGroups();
        } else {
            return super.onOptionsItemSelected(item);
        }

        return true;
    }

    private void setHasChanges() {
        _hasChanges = true;
        _backPressHandler.setEnabled(true);
    }

    private void updateEmptyState() {
        int count = _adapter.getItemCount();
        _sectionLabel.setText(getResources().getQuantityString(R.plurals.folder_count, count, count));
        boolean empty = count == 0;
        _groupsCard.setVisibility(empty ? View.GONE : View.VISIBLE);
        _sectionLabel.setVisibility(empty ? View.GONE : View.VISIBLE);
        _emptyStateView.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private class BackPressHandler extends OnBackPressedCallback {
        public BackPressHandler() {
            super(false);
        }

        @Override
        public void handleOnBackPressed() {
            discardAndFinish();
        }
    }
}
