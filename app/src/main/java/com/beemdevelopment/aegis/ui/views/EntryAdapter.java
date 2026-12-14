package com.beemdevelopment.aegis.ui.views;

import static androidx.recyclerview.widget.RecyclerView.NO_POSITION;

import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.AccountNamePosition;
import com.beemdevelopment.aegis.CopyBehavior;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.SortCategory;
import com.beemdevelopment.aegis.ViewMode;
import com.beemdevelopment.aegis.helpers.EntrySearch;
import com.beemdevelopment.aegis.helpers.FolderListBuilder;
import com.beemdevelopment.aegis.helpers.ItemTouchHelperAdapter;
import com.beemdevelopment.aegis.helpers.comparators.FavoriteComparator;
import com.beemdevelopment.aegis.otp.HotpInfo;
import com.beemdevelopment.aegis.otp.OtpInfo;
import com.beemdevelopment.aegis.otp.OtpInfoException;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.ui.models.ErrorCardInfo;
import com.beemdevelopment.aegis.util.CollectionUtils;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

public class EntryAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> implements ItemTouchHelperAdapter {
    private EntryListView _view;
    private EntryList _entryList;
    private List<VaultEntry> _selectedEntries;
    private Collection<VaultGroup> _groups;
    private Map<UUID, Integer> _usageCounts;
    private Map<UUID, Long> _lastUsedTimestamps;
    private VaultEntry _focusedEntry;
    private VaultEntry _clickedEntry;
    private Preferences.CodeGrouping _codeGroupSize;
    private AccountNamePosition _accountNamePosition;
    private boolean _showIcon;
    private boolean _showNextCode;
    private boolean _showExpirationState;
    private boolean _onlyShowNecessaryAccountNames;
    private boolean _highlightEntry;
    private boolean _tempHighlightEntry;
    private boolean _tapToReveal;
    private int _tapToRevealTime;
    private CopyBehavior _copyBehavior;
    private int _searchBehaviorMask;
    private Set<UUID> _groupFilter;
    private SortCategory _sortCategory;
    private ViewMode _viewMode;
    private String _searchFilter;
    private boolean _isPeriodUniform = true;
    private boolean _hapticOnCopy = true;
    private int _uniformPeriod = -1;
    private Handler _dimHandler;
    private Handler _doubleTapHandler;
    private boolean _pauseFocused;
    private boolean _folderView;
    private Set<String> _collapsedFolders = new HashSet<>();
    // OTP Valid: folder navigation. The overview (start screen) lists the folders,
    // an opened folder lists its entries. Both are only used with the folder view.
    private boolean _showOverview;
    private boolean _showSupportHint;
    private Collection<VaultGroup> _overviewGroups = new ArrayList<>();

    // keeps track of the EntryHolders that are currently bound
    private List<EntryHolder> _holders;

    public EntryAdapter(EntryListView view) {
        _entryList = new EntryList();
        _selectedEntries = new ArrayList<>();
        _groupFilter = new TreeSet<>();
        _holders = new ArrayList<>();
        _dimHandler = new Handler();
        _doubleTapHandler = new Handler();
        _view = view;
    }

    public void destroy() {
        for (EntryHolder holder : _holders) {
            holder.destroy();
        }
        _view = null;
    }

    public void setCodeGroupSize(Preferences.CodeGrouping codeGroupSize) {
        _codeGroupSize = codeGroupSize;
    }

    public void setAccountNamePosition(AccountNamePosition accountNamePosition) {
        _accountNamePosition = accountNamePosition;
    }

    public void setOnlyShowNecessaryAccountNames(boolean onlyShowNecessaryAccountNames) {
        _onlyShowNecessaryAccountNames = onlyShowNecessaryAccountNames;
    }

    public void setShowIcon(boolean showIcon) {
        _showIcon = showIcon;
    }

    public void setShowNextCode(boolean showNextCode) {
        _showNextCode = showNextCode;
    }

    public void setShowExpirationState(boolean showExpirationState) {
        _showExpirationState = showExpirationState;
    }

    public void setTapToReveal(boolean tapToReveal) {
        boolean changed = _tapToReveal != tapToReveal;
        _tapToReveal = tapToReveal;

        // OTP Valid: Secret Mode can be switched from the toolbar while the list is shown
        if (changed) {
            for (EntryHolder holder : _holders) {
                if (tapToReveal && !holder.getEntry().equals(_focusedEntry)) {
                    holder.hideCode();
                } else if (!tapToReveal && holder.isHidden()) {
                    holder.revealCode();
                }
            }
        }
    }

    public void setTapToRevealTime(int number) {
        _tapToRevealTime = number;
    }

    public void setHighlightEntry(boolean highlightEntry) {
        _highlightEntry = highlightEntry;
    }

    public void setTempHighlightEntry(boolean highlightEntry) {
        _tempHighlightEntry = highlightEntry;
    }

    public void setCopyBehavior(CopyBehavior copyBehavior) { _copyBehavior = copyBehavior; }

    public void setHapticOnCopy(boolean hapticOnCopy) { _hapticOnCopy = hapticOnCopy; }

    private void performCopyHaptic(View view) {
        if (!_hapticOnCopy) {
            return;
        }

        int feedback = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                ? HapticFeedbackConstants.CONFIRM
                : HapticFeedbackConstants.VIRTUAL_KEY;
        view.performHapticFeedback(feedback);
    }

    public void setSearchBehaviorMask(int searchBehaviorMask) { _searchBehaviorMask = searchBehaviorMask; }

    public void setPauseFocused(boolean pauseFocused) {
        _pauseFocused = pauseFocused;
    }

    public void setFolderView(boolean folderView) {
        _folderView = folderView;
    }

    public boolean isFolderView() {
        return _folderView;
    }

    public void setCollapsedFolders(@NonNull Set<String> collapsedFolders) {
        _collapsedFolders = new HashSet<>(collapsedFolders);
    }

    private void toggleFolder(@NonNull String key) {
        if (!_collapsedFolders.remove(key)) {
            _collapsedFolders.add(key);
        }

        _view.onFolderCollapseChanged(new HashSet<>(_collapsedFolders));
        refreshEntryList();
    }

    public void setErrorCardInfo(ErrorCardInfo info) {
        if (Objects.equals(info, _entryList.getErrorCardInfo())) {
            return;
        }

        replaceEntryList(createEntryList(
                _entryList.getEntries(),
                _entryList.getShownEntries(),
                info
        ));
    }

    /**
     * Returns the entry at the given position, or null if there is no entry at that position.
     */
    @Nullable
    public VaultEntry getEntryAtPosition(int position) {
        return _entryList.getEntryAtPosition(position);
    }

    public int getEntryPosition(VaultEntry entry) {
        return _entryList.translateEntryIndexToPos(_entryList.getShownEntries().indexOf(entry));
    }

    public void setEntries(List<VaultEntry> entries) {
        // TODO: Move these fields to separate dedicated model for the UI
        for (VaultEntry entry : entries) {
            entry.setUsageCount(_usageCounts.containsKey(entry.getUUID()) ? _usageCounts.get(entry.getUUID()) : 0);
            entry.setLastUsedTimestamp(_lastUsedTimestamps.containsKey(entry.getUUID()) ? _lastUsedTimestamps.get(entry.getUUID()) : 0);
        }

        replaceEntryList(createEntryList(
                entries,
                calculateShownEntries(entries),
                _entryList.getErrorCardInfo()
        ));
    }

    public void clearEntries() {
        replaceEntryList(new EntryList());
    }

    public int translateEntryPosToIndex(int position) {
        return _entryList.translateEntryPosToIndex(position);
    }

    private boolean isEntryFiltered(VaultEntry entry) {
        Set<UUID> groups = entry.getGroups();

        if (_searchFilter != null) {
            // Return true if not all words match at least one of the relevant fields
            return !EntrySearch.matches(entry, _searchFilter, _searchBehaviorMask, _groups);
        }

        if (!_groupFilter.isEmpty()) {
            if (groups.isEmpty() && !_groupFilter.contains(null)) {
                return true;
            }
            if (!groups.isEmpty() && _groupFilter.stream().filter(Objects::nonNull).noneMatch(groups::contains)) {
                return true;
            }
        }

        return false;
    }

    public void refresh(boolean hard) {
        if (hard) {
            refreshEntryList();
        } else {
            for (EntryHolder holder : _holders) {
                holder.refresh();
                holder.showIcon(_showIcon);
            }
        }
    }

    public void setGroupFilter(@NonNull Set<UUID> groups) {
        if (_groupFilter.equals(groups)) {
            return;
        }

        _groupFilter = groups;
        refreshEntryList();
    }

    public void setSortCategory(SortCategory category, boolean apply) {
        if (_sortCategory == category) {
            return;
        }

        _sortCategory = category;
        if (apply) {
            refreshEntryList();
        }
    }

    public String getSearchFilter() {
        return _searchFilter;
    }

    public void setSearchFilter(String search) {
        String newSearchFilter = (search != null && !search.isEmpty())
                ? search.toLowerCase().trim() : null;

        if (!Objects.equals(_searchFilter, newSearchFilter)) {
            _searchFilter = newSearchFilter;
            refreshEntryList();
        }
    }

    /**
     * OTP Valid: switches between the folder overview and a folder in one step. The content is
     * replaced as a whole (the list view turns item animations off for it) instead of animating
     * the difference: rows of the old page would
     * otherwise move and fade out while the item decorations already measure them against the
     * new page, so they were drawn without their side margins (wider) and with wrong corners.
     */
    public void showFolder(@NonNull Set<UUID> groups, boolean showOverview) {
        int oldCount = getItemCount();
        _groupFilter = groups;
        _showOverview = showOverview;
        _entryList = createEntryList(
                _entryList.getEntries(),
                calculateShownEntries(_entryList.getEntries()),
                _entryList.getErrorCardInfo()
        );
        updatePeriodUniformity();
        notifyItemRangeRemoved(0, oldCount);
        notifyItemRangeInserted(0, getItemCount());
        _view.onListChange();
    }

    private void refreshEntryList() {
        replaceEntryList(createEntryList(
                _entryList.getEntries(),
                calculateShownEntries(_entryList.getEntries()),
                _entryList.getErrorCardInfo()
        ));
    }

    private void replaceEntryList(EntryList newEntryList) {
        DiffUtil.DiffResult diffRes = DiffUtil.calculateDiff(new DiffCallback(_entryList, newEntryList));
        _entryList = newEntryList;
        updatePeriodUniformity();

        // This scroll position trick is required in order to not have the recycler view
        // jump to some random position after a large change (like resorting entries)
        // Related: https://issuetracker.google.com/issues/70149059
        int scrollPos = _view.getScrollPosition();
        diffRes.dispatchUpdatesTo(this);
        _view.scrollToPosition(scrollPos);
        _view.onListChange();
    }

    private EntryList createEntryList(List<VaultEntry> entries, List<VaultEntry> shownEntries, @Nullable ErrorCardInfo errorCardInfo) {
        List<FolderListBuilder.Row> rows = null;
        if (_folderView) {
            if (_searchFilter != null) {
                // While searching, all folders are expanded so that every match is visible
                rows = FolderListBuilder.build(shownEntries, _groups, _collapsedFolders, true);
            } else if (_showOverview) {
                // The overview always counts all entries, whatever folder was open before
                List<VaultEntry> allEntries = new ArrayList<>(entries);
                sortEntries(allEntries, _sortCategory);
                rows = FolderListBuilder.buildOverview(allEntries, _overviewGroups);
            } else {
                rows = FolderListBuilder.buildFolder(shownEntries);
            }
        }

        return new EntryList(entries, shownEntries, rows, errorCardInfo);
    }

    private List<VaultEntry> calculateShownEntries(List<VaultEntry> entries) {
        List<VaultEntry> res = new ArrayList<>();
        for (VaultEntry entry : entries) {
            if (!isEntryFiltered(entry)) {
                res.add(entry);
            }
        }

        sortEntries(res, _sortCategory);
        return res;
    }

    private static void sortEntries(List<VaultEntry> entries, SortCategory sortCategory) {
        if (sortCategory != null) {
            Comparator<VaultEntry> comparator = sortCategory.getComparator();
            if (comparator != null) {
                Collections.sort(entries, comparator);
            }
        }

        Comparator<VaultEntry> favoriteComparator = new FavoriteComparator();
        Collections.sort(entries, favoriteComparator);
    }

    private boolean isEntryDraggable(VaultEntry entry) {
        return entry != null
                && isDragAndDropAllowed()
                && _selectedEntries.size() == 1
                && !_selectedEntries.get(0).isFavorite()
                && _selectedEntries.get(0) == entry;
    }

    public void setViewMode(ViewMode viewMode) {
        _viewMode = viewMode;
    }

    public void setUsageCounts(Map<UUID, Integer> usageCounts) { _usageCounts = usageCounts; }

    public Map<UUID, Integer> getUsageCounts() { return _usageCounts; }

    public void setGroups(Collection<VaultGroup> groups) {
        _groups = groups;
        if (_folderView) {
            refreshEntryList();
        }
    }

    /**
     * Sets all groups of the vault (including empty ones) for the folder overview.
     */
    public void setOverviewGroups(@NonNull Collection<VaultGroup> groups) {
        _overviewGroups = new ArrayList<>(groups);
        if (_folderView && _showOverview) {
            refreshEntryList();
        }
    }

    public void setShowOverview(boolean showOverview) {
        if (_showOverview == showOverview) {
            return;
        }

        _showOverview = showOverview;
        if (_folderView) {
            refreshEntryList();
        }
    }

    /**
     * OTP Valid: whether to show the support notice at the end of the folder overview.
     */
    public void setShowSupportHint(boolean show) {
        if (_showSupportHint == show) {
            return;
        }
        _showSupportHint = show;
        notifyItemChanged(getItemCount() - 1);
    }

    public boolean isOverviewShown() {
        return _folderView && _showOverview && _searchFilter == null;
    }

    public boolean isPositionFolderLink(int position) {
        FolderListBuilder.Row row = _entryList.getRow(position);
        return row != null && row.isLink();
    }

    public boolean isPositionAddRow(int position) {
        FolderListBuilder.Row row = _entryList.getRow(position);
        return row != null && row.isAdd();
    }

    public void setLastUsedTimestamps(Map<UUID, Long> lastUsedTimestamps) { _lastUsedTimestamps = lastUsedTimestamps; }

    public Map<UUID, Long> getLastUsedTimestamps() { return _lastUsedTimestamps; }

    public int getShownFavoritesCount() {
        return (int) _entryList.getShownEntries().stream().filter(VaultEntry::isFavorite).count();
    }

    @Override
    public void onItemDismiss(int position) {

    }

    /**
     * Called when an entry row was swiped. The row is put back in place, the action
     * itself (pin, or edit/move) is up to the listener.
     */
    public void onItemSwiped(int position, boolean toRight) {
        VaultEntry entry = _entryList.getEntryAtPosition(position);
        if (position != NO_POSITION) {
            notifyItemChanged(position);
        }
        if (entry != null) {
            _view.onEntrySwiped(entry, toRight);
        }
    }

    public boolean isSelectionActive() {
        return !_selectedEntries.isEmpty();
    }

    @Override
    public void onItemDrop(int position) {
        // moving entries is not allowed when a filter is applied
        // footer cant be moved, nor can items be moved below it
        if (!_groupFilter.isEmpty() || _entryList.isPositionFooter(position) || _entryList.isPositionErrorCard(position)) {
            return;
        }

        VaultEntry entry = _entryList.getEntryAtPosition(position);
        if (entry != null) {
            _view.onEntryDrop(entry);
        }
    }

    @Override
    public void onItemMove(int firstPosition, int secondPosition) {
        // Moving entries is not allowed when a filter is applied. The footer can't be
        // moved, nor can items be moved below it
        if (!_groupFilter.isEmpty()
                || _entryList.isPositionFooter(firstPosition) || _entryList.isPositionFooter(secondPosition)
                || _entryList.isPositionErrorCard(firstPosition) || _entryList.isPositionErrorCard(secondPosition)) {
            return;
        }

        // In the folder view, entries can only be moved within their own folder
        if (!canMoveEntry(firstPosition, secondPosition)) {
            return;
        }

        // Notify the vault about the entry position change first
        VaultEntry firstEntry = _entryList.getEntryAtPosition(firstPosition);
        VaultEntry secondEntry = _entryList.getEntryAtPosition(secondPosition);
        _view.onEntryMove(firstEntry, secondEntry);

        // Then update the visual end
        List<VaultEntry> newEntries = new ArrayList<>(_entryList.getEntries());
        CollectionUtils.move(newEntries, newEntries.indexOf(firstEntry), newEntries.indexOf(secondEntry));
        replaceEntryList(createEntryList(
                newEntries,
                calculateShownEntries(newEntries),
                _entryList.getErrorCardInfo()
        ));
    }

    /**
     * Reports whether the entry at the first position may be moved to the second position.
     */
    public boolean canMoveEntry(int fromPosition, int toPosition) {
        if (fromPosition == NO_POSITION || toPosition == NO_POSITION
                || _entryList.isPositionFooter(fromPosition) || _entryList.isPositionFooter(toPosition)
                || _entryList.isPositionErrorCard(fromPosition) || _entryList.isPositionErrorCard(toPosition)) {
            return false;
        }

        if (_entryList.hasRows()) {
            FolderListBuilder.Row from = _entryList.getRow(fromPosition);
            FolderListBuilder.Row to = _entryList.getRow(toPosition);
            return from != null && to != null
                    && from.getEntry() != null && to.getEntry() != null
                    && from.getSection().getType() != FolderListBuilder.Section.Type.FAVORITES
                    && from.getSection().getKey().equals(to.getSection().getKey());
        }

        // Favorites stay on top and can't be moved
        return _entryList.translateEntryPosToIndex(toPosition) >= getShownFavoritesCount();
    }

    public boolean isPositionFolderHeader(int position) {
        return _entryList.isPositionHeader(position);
    }

    @Override
    public int getItemViewType(int position) {
        if (_entryList.isPositionErrorCard(position)) {
            return R.layout.card_error;
        }

        if (_entryList.isPositionFooter(position)) {
            return R.layout.card_footer;
        }

        if (_entryList.isPositionHeader(position)) {
            return R.layout.card_folder_header;
        }

        FolderListBuilder.Row row = _entryList.getRow(position);
        if (row != null && row.isLink()) {
            return R.layout.card_folder_link;
        }
        if (row != null && row.isAdd()) {
            return R.layout.card_add_row;
        }

        return _viewMode.getLayoutId();
    }

    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());

        RecyclerView.ViewHolder holder;
        View view = inflater.inflate(viewType, parent, false);

        if (viewType == R.layout.card_error) {
            holder = new ErrorCardHolder(view, Objects.requireNonNull(_entryList.getErrorCardInfo()));
        }  else if (viewType == R.layout.card_footer) {
            holder = new FooterView(view);
        } else if (viewType == R.layout.card_folder_header) {
            holder = new FolderHeaderHolder(view);
        } else if (viewType == R.layout.card_folder_link) {
            holder = new FolderLinkHolder(view);
        } else if (viewType == R.layout.card_add_row) {
            holder = new AddRowHolder(view);
        } else {
            holder = new EntryHolder(view);
        }

        if (_showIcon && holder instanceof EntryHolder) {
            _view.setPreloadView(((EntryHolder) holder).getIconView());
        }

        return holder;
    }

    @Override
    public void onViewRecycled(RecyclerView.ViewHolder holder) {
        if (holder instanceof EntryHolder) {
            ((EntryHolder) holder).stopRefreshLoop();
            _holders.remove(holder);
        }
    }

    @Override
    public void onBindViewHolder(final RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof EntryHolder) {
            bindEntry((EntryHolder) holder, Objects.requireNonNull(_entryList.getEntryAtPosition(position)));
        } else if (holder instanceof FolderHeaderHolder) {
            bindFolderHeader((FolderHeaderHolder) holder, _entryList.getRow(position).getSection());
        } else if (holder instanceof FolderLinkHolder) {
            bindFolderLink((FolderLinkHolder) holder, Objects.requireNonNull(_entryList.getRow(position).getLink()));
        } else if (holder instanceof AddRowHolder) {
            bindAddRow((AddRowHolder) holder, _entryList.getRow(position).getSection().getType() == FolderListBuilder.Section.Type.SYSTEM);
        } else if (holder instanceof FooterView) {
            ((FooterView) holder).refresh();
        }
    }

    private void bindEntry(EntryHolder entryHolder, VaultEntry entry) {
        boolean hidden = _tapToReveal && !entry.equals(_focusedEntry);
        boolean paused = _pauseFocused && entry.equals(_focusedEntry);
        boolean dimmed = (_highlightEntry || _tempHighlightEntry) && _focusedEntry != null && !_focusedEntry.equals(entry);
        boolean showProgress = entry.getInfo() instanceof TotpInfo && shouldShowEntryProgress((TotpInfo) entry.getInfo(), getMostFrequentPeriod());
        boolean showAccountName = true;
        if (_onlyShowNecessaryAccountNames) {
            // Only show account name when there's multiple entries found with the same issuer.
            showAccountName = _entryList.getEntries().stream()
                    .filter(x -> x.getIssuer().equals(entry.getIssuer()))
                    .count() > 1;
        }

        AccountNamePosition accountNamePosition = showAccountName ? _accountNamePosition : AccountNamePosition.HIDDEN;
        entryHolder.setData(entry, _codeGroupSize, _viewMode, accountNamePosition, _showIcon, showProgress, hidden, paused, dimmed, _showExpirationState, _showNextCode);
        entryHolder.setFocused(_selectedEntries.contains(entry));
        entryHolder.setShowDragHandle(isEntryDraggable(entry));

        if (_showIcon) {
            entryHolder.loadIcon(_view);
        }

        entryHolder.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean handled = false;

                if (_selectedEntries.isEmpty()) {
                    if (_highlightEntry || _tempHighlightEntry || _tapToReveal) {
                        if (_focusedEntry != null && _focusedEntry.equals(entry)) {
                            resetFocus();
                        } else {
                            focusEntry(entry, _tapToRevealTime);

                            // Prevent copying when singletap is set and the entry is being revealed
                            handled = _copyBehavior == CopyBehavior.SINGLETAP && _tapToReveal;
                        }
                    }

                    switch (_copyBehavior) {
                        case SINGLETAP:
                            if (!handled) {
                                _view.onEntryCopy(entry);
                                entryHolder.animateCopyText();
                                performCopyHaptic(entryHolder.itemView);
                                _clickedEntry = null;
                            }
                            break;
                        case DOUBLETAP:
                            _doubleTapHandler.postDelayed(() -> _clickedEntry = null, ViewConfiguration.getDoubleTapTimeout());

                            if(entry == _clickedEntry) {
                                _view.onEntryCopy(entry);
                                entryHolder.animateCopyText();
                                performCopyHaptic(entryHolder.itemView);
                                _clickedEntry = null;
                            } else {
                                _clickedEntry = entry;
                            }
                            break;
                    }

                    incrementUsageCount(entry);
                } else {
                    if (_selectedEntries.contains(entry)) {
                        _view.onDeselect(entry);
                        removeSelectedEntry(entry);
                        entryHolder.setFocusedAndAnimate(false);
                    } else {
                        entryHolder.setFocusedAndAnimate(true);
                        addSelectedEntry(entry);
                        _view.onSelect(entry);
                    }
                }

                if (!handled) {
                    _view.onEntryClick(entry);
                }
            }
        });
        entryHolder.itemView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                int adapterPosition = entryHolder.getBindingAdapterPosition();
                // OTP Valid: in list and grid mode a long press opens the account sheet. The
                // Aegis selection mode stays reachable from there, and keeps its long press.
                if (_viewMode.isListStyle() && _selectedEntries.isEmpty()) {
                    VaultEntry sheetEntry = _entryList.getEntryAtPosition(adapterPosition);
                    if (sheetEntry == null) {
                        return false;
                    }
                    _view.onEntrySheet(sheetEntry);
                    return true;
                }

                if (_selectedEntries.isEmpty()) {
                    entryHolder.setFocusedAndAnimate(true);
                }

                VaultEntry longClickedEntry = _entryList.getEntryAtPosition(adapterPosition);
                if (longClickedEntry == null) {
                    return false;
                }

                boolean returnVal = _view.onLongEntryClick(longClickedEntry);
                if (_selectedEntries.size() == 0 || isEntryDraggable(entry)) {
                    _view.startDrag(entryHolder);
                }

                return returnVal;
            }
        });
        entryHolder.itemView.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                // Start drag if this is the only item selected
                if (event.getActionMasked() == MotionEvent.ACTION_MOVE
                        && isEntryDraggable(entryHolder.getEntry())) {
                    _view.startDrag(entryHolder);
                    return true;
                }
                return false;
            }
        });
        entryHolder.setOnRefreshClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // this will only be called if the entry is of type HotpInfo
                try {
                    ((HotpInfo) entry.getInfo()).incrementCounter();
                    focusEntry(entry, _tapToRevealTime);
                } catch (OtpInfoException e) {
                    throw new RuntimeException(e);
                }

                // notify the listener that the counter has been incremented
                // this gives it a chance to save the vault
                _view.onEntryChange(entry);

                // finally, refresh the code in the UI
                entryHolder.refreshCode();
            }
        });

        _holders.add(entryHolder);
    }

    private void bindFolderHeader(FolderHeaderHolder holder, FolderListBuilder.Section section) {
        holder.setData(section);
        if (section.isCollapsible()) {
            holder.itemView.setOnClickListener(v -> toggleFolder(section.getKey()));
        } else {
            holder.itemView.setOnClickListener(null);
            holder.itemView.setClickable(false);
        }
    }

    private void bindFolderLink(FolderLinkHolder holder, FolderListBuilder.FolderLink link) {
        holder.setData(link);
        holder.itemView.setOnClickListener(v -> _view.onFolderOpen(link));
        holder.itemView.setOnLongClickListener(v -> {
            if (link.getType() != FolderListBuilder.FolderLink.Type.GROUP) {
                return false;
            }
            _view.onFolderLongClick(link);
            return true;
        });
    }

    private void bindAddRow(AddRowHolder holder, boolean inOverview) {
        holder.setData(inOverview);
        holder.itemView.setOnClickListener(v -> _view.onAddClick(inOverview));
    }

    private void updatePeriodUniformity() {
        int mostFrequentPeriod = getMostFrequentPeriod();
        boolean uniform = isPeriodUniform();
        if (uniform == _isPeriodUniform && mostFrequentPeriod == _uniformPeriod) {
            return;
        }

        _isPeriodUniform = uniform;
        _uniformPeriod = mostFrequentPeriod;

        for (EntryHolder holder : _holders) {
            if ((holder.getEntry().getInfo() instanceof TotpInfo)) {
                holder.setShowProgress(shouldShowEntryProgress((TotpInfo) holder.getEntry().getInfo(), mostFrequentPeriod));
            }
        }

        _view.onPeriodUniformityChanged(_isPeriodUniform, _uniformPeriod);
    }

    /**
     * Reports whether an entry gets its own countdown. In list and grid mode every TOTP entry shows
     * its own small ring, otherwise only entries whose period differs from the rest.
     */
    private boolean shouldShowEntryProgress(TotpInfo info, int mostFrequentPeriod) {
        return _viewMode.isListStyle() || info.getPeriod() != mostFrequentPeriod;
    }

    public int getMostFrequentPeriod() {
        List<TotpInfo> infos = new ArrayList<>();
        for (VaultEntry entry : _entryList.getShownEntries()) {
            OtpInfo info = entry.getInfo();
            if (info instanceof TotpInfo) {
                infos.add((TotpInfo) info);
            }
        }

        if (infos.isEmpty()) {
            return -1;
        }

        if (infos.size() == 1) {
            return infos.get(0).getPeriod();
        }

        Map<Integer, Integer> occurrences = new HashMap<>();
        for (TotpInfo info : infos) {
            int period = info.getPeriod();
            if(occurrences.containsKey(period)) {
                occurrences.put(period, occurrences.get(period) + 1);
            } else {
                occurrences.put(period, 1);
            }
        }

        Integer maxValue = 0;
        Integer maxKey = 0;
        for (Map.Entry<Integer, Integer> entry : occurrences.entrySet()){
            if(entry.getValue() > maxValue){
                maxValue = entry.getValue();
                maxKey = entry.getKey();
            }
        }

        return maxValue > 1 ? maxKey : -1;
    }

    public void focusEntry(VaultEntry entry, int secondsToFocus) {
        _focusedEntry = entry;
        _dimHandler.removeCallbacksAndMessages(null);

        for (EntryHolder holder : _holders) {
            if (!holder.getEntry().equals(_focusedEntry)) {
                if (_highlightEntry || _tempHighlightEntry) {
                    holder.dim();
                }
                if (_tapToReveal) {
                    holder.hideCode();
                }
                if (_pauseFocused) {
                    holder.setPaused(false);
                }
            } else {
                if (_highlightEntry || _tempHighlightEntry) {
                    holder.highlight();
                }
                if (_tapToReveal) {
                    holder.revealCode();
                }
                if (_pauseFocused) {
                    holder.setPaused(true);
                }
            }
        }

        _dimHandler.postDelayed(this::resetFocus, secondsToFocus * 1000);
    }

    private void resetFocus() {
        for (EntryHolder holder : _holders) {
            if (_focusedEntry != null) {
                holder.highlight();
            }
            if (_tapToReveal) {
                holder.hideCode();
            }
            if (_pauseFocused) {
                holder.setPaused(false);
            }
        }

        _focusedEntry = null;
        _tempHighlightEntry = false;
    }

    private void updateDraggableStatus() {
        for (EntryHolder holder : _holders) {
            VaultEntry entry = holder.getEntry();
            if (isEntryDraggable(entry)) {
                holder.setShowDragHandle(true);
                _view.setSelectedEntry(entry);
                break;
            }

            holder.setShowDragHandle(false);
        }
    }

    public void removeSelectedEntry(VaultEntry entry) {
        _selectedEntries.remove(entry);
        updateDraggableStatus();
    }

    public void addSelectedEntry(VaultEntry entry) {
        if (_focusedEntry != null) {
            resetFocus();
        }

        _selectedEntries.add(entry);
        updateDraggableStatus();
    }

    public List<VaultEntry> selectAllEntries() {
        _selectedEntries.clear();

        for (VaultEntry entry: _entryList.getShownEntries()) {
            for (EntryHolder holder: _holders) {
                if (holder.getEntry().equals(entry)) {
                    holder.setFocused(true);
                }
            }

            _selectedEntries.add(entry);
            updateDraggableStatus();
        }

        return new ArrayList<>(_selectedEntries);
    }

    public void deselectAllEntries() {
        for (VaultEntry entry: _selectedEntries) {
            for (EntryHolder holder : _holders) {
                // An entry can be shown in multiple folders, so don't stop at the first match
                if (holder.getEntry().equals(entry)) {
                    holder.setFocusedAndAnimate(false);
                }
            }
        }

        _selectedEntries.clear();

        updateDraggableStatus();
    }

    private void incrementUsageCount(VaultEntry entry) {
        if (!_usageCounts.containsKey(entry.getUUID())) {
            _usageCounts.put(entry.getUUID(), 1);
        } else {
            int usageCount = _usageCounts.get(entry.getUUID());
            _usageCounts.put(entry.getUUID(), ++usageCount);
        }

        _lastUsedTimestamps.put(entry.getUUID(), new Date().getTime());
    }

    public boolean isDragAndDropAllowed() {
        return _sortCategory == SortCategory.CUSTOM && _groupFilter.isEmpty() && _searchFilter == null;
    }

    public boolean isPeriodUniform() {
        return isPeriodUniform(getMostFrequentPeriod());
    }

    private static boolean isPeriodUniform(int period) {
        return period != -1;
    }

    @Override
    public int getItemCount() {
        return _entryList.getItemCount();
    }

    public int getShownEntriesCount() {
        return _entryList.getShownEntries().size();
    }

    public boolean isPositionFooter(int position) {
        return _entryList.isPositionFooter(position);
    }

    public boolean isPositionErrorCard(int position) {
        return _entryList.isPositionErrorCard(position);
    }

    public boolean isErrorCardShown() {
        return _entryList.isErrorCardShown();
    }

    private class FooterView extends RecyclerView.ViewHolder {
        View _footerView;

        public FooterView(@NonNull View itemView) {
            super(itemView);
            _footerView = itemView;
        }

        public void refresh() {
            int entriesShown = getShownEntriesCount();
            SpannableString entriesShownSpannable = new SpannableString(_footerView.getResources().getQuantityString(R.plurals.entries_shown, entriesShown, entriesShown));

            String entriesShownString = String.format("%d", entriesShown);
            int spanStart = entriesShownSpannable.toString().indexOf(entriesShownString);
            if (spanStart >= 0) {
                int spanEnd = spanStart + entriesShownString.length();
                entriesShownSpannable.setSpan(new StyleSpan(Typeface.BOLD), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }

            TextView textView = _footerView.findViewById(R.id.entries_shown_count);
            textView.setText(entriesShownSpannable);

            View supportCard = _footerView.findViewById(R.id.card_support);
            supportCard.setVisibility(_showSupportHint && isOverviewShown() ? View.VISIBLE : View.GONE);
            supportCard.setOnClickListener(v -> _view.onSupportClick());
            _footerView.findViewById(R.id.button_close_support).setOnClickListener(v -> _view.onSupportClose());
        }
    }

    private static class EntryList {
        private final List<VaultEntry> _entries;
        private final List<VaultEntry> _shownEntries;
        // Only set when the folder view is enabled
        private final List<FolderListBuilder.Row> _rows;
        private final ErrorCardInfo _errorCardInfo;

        public EntryList() {
            this(new ArrayList<>(), new ArrayList<>(), null, null);
        }

        public EntryList(
                @NonNull List<VaultEntry> entries,
                @NonNull List<VaultEntry> shownEntries,
                @Nullable List<FolderListBuilder.Row> rows,
                @Nullable ErrorCardInfo errorCardInfo
        ) {
            _entries = entries;
            _shownEntries = shownEntries;
            _rows = rows;
            _errorCardInfo = errorCardInfo;
        }

        public List<VaultEntry> getEntries() {
            return _entries;
        }

        public List<VaultEntry> getShownEntries() {
            return _shownEntries;
        }

        public boolean hasRows() {
            return _rows != null;
        }

        private int getContentCount() {
            return _rows != null ? _rows.size() : _shownEntries.size();
        }

        public int getItemCount() {
            // Always at least one item because of the footer
            // Two in case there's also an error card
            int baseCount = 1;
            if (isErrorCardShown()) {
                baseCount++;
            }

            return baseCount + getContentCount();
        }

        @Nullable
        public ErrorCardInfo getErrorCardInfo() {
            return _errorCardInfo;
        }

        public boolean isErrorCardShown() {
            return _errorCardInfo != null;
        }

        public boolean isPositionErrorCard(int position) {
            return isErrorCardShown() && position == 0;
        }

        public boolean isPositionFooter(int position) {
            return position == (getItemCount() - 1);
        }

        private int translatePosToContentIndex(int position) {
            if (position == NO_POSITION) {
                return NO_POSITION;
            }

            int index = isErrorCardShown() ? position - 1 : position;
            if (index < 0 || index >= getContentCount()) {
                return NO_POSITION;
            }

            return index;
        }

        /**
         * Returns the folder row at the given position, or null if there is none.
         */
        @Nullable
        public FolderListBuilder.Row getRow(int position) {
            if (_rows == null) {
                return null;
            }

            int index = translatePosToContentIndex(position);
            return index == NO_POSITION ? null : _rows.get(index);
        }

        public boolean isPositionHeader(int position) {
            FolderListBuilder.Row row = getRow(position);
            return row != null && row.isHeader();
        }

        @Nullable
        public VaultEntry getEntryAtPosition(int position) {
            int index = translatePosToContentIndex(position);
            if (index == NO_POSITION) {
                return null;
            }

            return _rows != null ? _rows.get(index).getEntry() : _shownEntries.get(index);
        }

        /**
         * Translates the given entry position in the recycler view, to its index in the shown entries list.
         */
        public int translateEntryPosToIndex(int position) {
            if (position == NO_POSITION) {
                return NO_POSITION;
            }

            if (_rows != null) {
                VaultEntry entry = getEntryAtPosition(position);
                return entry == null ? NO_POSITION : _shownEntries.indexOf(entry);
            }

            if (isErrorCardShown()) {
                position -= 1;
            }

            return position;
        }

        /**
         * Translates the given entry index in the shown entries list, to its position in the recycler view.
         * In the folder view, this is the first position the entry is shown at, if any.
         */
        public int translateEntryIndexToPos(int index) {
            if (index == NO_POSITION) {
                return NO_POSITION;
            }

            if (_rows != null) {
                VaultEntry entry = _shownEntries.get(index);
                int rowIndex = NO_POSITION;
                for (int i = 0; i < _rows.size(); i++) {
                    if (entry.equals(_rows.get(i).getEntry())) {
                        rowIndex = i;
                        break;
                    }
                }

                if (rowIndex == NO_POSITION) {
                    return NO_POSITION;
                }
                index = rowIndex;
            }

            if (isErrorCardShown()) {
                index += 1;
            }

            return index;
        }

        /**
         * Returns a key that identifies the item at the given position, for use with DiffUtil.
         */
        @NonNull
        public String getItemId(int position) {
            if (isPositionErrorCard(position)) {
                return "error";
            }
            if (isPositionFooter(position)) {
                return "footer";
            }
            if (_rows != null) {
                return _rows.get(translatePosToContentIndex(position)).getId();
            }

            VaultEntry entry = getEntryAtPosition(position);
            return entry == null ? "none" : "entry:" + entry.getUUID();
        }
    }

    private static class DiffCallback extends DiffUtil.Callback {
        private final EntryList _old;
        private final EntryList _new;

        public DiffCallback(EntryList oldList, EntryList newList) {
            _old = oldList;
            _new = newList;
        }

        @Override
        public int getOldListSize() {
            return _old.getItemCount();
        }

        @Override
        public int getNewListSize() {
            return _new.getItemCount();
        }

        @Override
        public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
            return _old.getItemId(oldItemPosition).equals(_new.getItemId(newItemPosition));
        }

        @Override
        public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
            if (_old.isPositionFooter(oldItemPosition) && _new.isPositionFooter(newItemPosition)) {
                return _old.getShownEntries().size() == _new.getShownEntries().size();
            }

            if (_old.isPositionErrorCard(oldItemPosition) && _new.isPositionErrorCard(newItemPosition)) {
                return Objects.equals(_old.getErrorCardInfo(), _new.getErrorCardInfo());
            }

            if (_old.isPositionHeader(oldItemPosition) && _new.isPositionHeader(newItemPosition)) {
                return _old.getRow(oldItemPosition).getSection()
                        .equals(_new.getRow(newItemPosition).getSection());
            }

            FolderListBuilder.Row oldRow = _old.getRow(oldItemPosition);
            FolderListBuilder.Row newRow = _new.getRow(newItemPosition);
            if (oldRow != null && newRow != null && oldRow.getEntry() == null && newRow.getEntry() == null) {
                return oldRow.hasSameContents(newRow);
            }

            return Objects.equals(_old.getEntryAtPosition(oldItemPosition),
                    _new.getEntryAtPosition(newItemPosition));
        }
    }

    public interface Listener {
        void onEntryClick(VaultEntry entry);
        boolean onLongEntryClick(VaultEntry entry);
        void onEntryMove(VaultEntry entry1, VaultEntry entry2);
        void onEntryDrop(VaultEntry entry);
        void onEntryChange(VaultEntry entry);
        void onEntryCopy(VaultEntry entry);
        void onPeriodUniformityChanged(boolean uniform, int period);
        void onSelect(VaultEntry entry);
        void onDeselect(VaultEntry entry);
        void onListChange();
        void onFolderCollapseChanged(Set<String> collapsedFolders);
        void onFolderOpen(FolderListBuilder.FolderLink link);
        void onFolderLongClick(FolderListBuilder.FolderLink link);
        void onAddClick(boolean inOverview);
        void onSupportClick();
        void onSupportClose();
        void onEntrySwiped(VaultEntry entry, boolean toRight);
    }
}
