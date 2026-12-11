package com.beemdevelopment.aegis.ui.views;

import static androidx.recyclerview.widget.RecyclerView.NO_POSITION;

import android.annotation.SuppressLint;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Region;
import android.os.Build;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LayoutAnimationController;
import android.widget.LinearLayout;

import androidx.annotation.AttrRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StyleRes;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.AccountNamePosition;
import com.beemdevelopment.aegis.CopyBehavior;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.SortCategory;
import com.beemdevelopment.aegis.VibrationPatterns;
import com.beemdevelopment.aegis.ViewMode;
import com.beemdevelopment.aegis.helpers.AnimationsHelper;
import com.beemdevelopment.aegis.helpers.FolderListBuilder;
import com.beemdevelopment.aegis.helpers.MetricsHelper;
import com.beemdevelopment.aegis.helpers.SimpleItemTouchHelperCallback;
import com.beemdevelopment.aegis.helpers.UiRefresher;
import com.beemdevelopment.aegis.helpers.VibrationHelper;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.beemdevelopment.aegis.ui.glide.GlideHelper;
import com.beemdevelopment.aegis.ui.models.ErrorCardInfo;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultGroup;
import com.bumptech.glide.Glide;
import com.bumptech.glide.ListPreloader;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.integration.recyclerview.RecyclerViewPreloader;
import com.bumptech.glide.util.ViewPreloadSizeProvider;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.ShapeAppearanceModel;
import com.google.common.base.Strings;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class EntryListView extends Fragment implements EntryAdapter.Listener {
    private EntryAdapter _adapter;
    private Listener _listener;
    private SimpleItemTouchHelperCallback _touchCallback;
    private ItemTouchHelper _touchHelper;
    private VibrationHelper _vibrationHelper;

    private RecyclerView _recyclerView;
    private RecyclerView.ItemDecoration _itemDecoration;
    private ViewPreloadSizeProvider<VaultEntry> _preloadSizeProvider;
    private TotpProgressBar _progressBar;
    private boolean _showProgress;
    // The view mode that is applied right now, and the one the user picked
    private ViewMode _viewMode;
    private ViewMode _preferredViewMode;
    private LinearLayout _emptyStateView;
    private View _noResultsView;

    private UiRefresher _refresher;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        _adapter = new EntryAdapter(this);
        _showProgress = false;
    }

    @Override
    public void onDestroy() {
        _adapter.destroy();
        super.onDestroy();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_entry_list_view, container, false);
        _progressBar = view.findViewById(R.id.progressBar);
        _vibrationHelper = new VibrationHelper(getContext());

        // set up the recycler view
        _recyclerView = view.findViewById(R.id.rvKeyProfiles);
        _recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                if (_listener != null) {
                    _listener.onScroll(dx, dy);
                }
            }
        });

        _recyclerView.setOnTouchListener((v, event) -> {
            if (_listener != null) {
                _listener.onEntryListTouch();
            }
            return false;
        });

        // set up icon preloading
        _preloadSizeProvider = new ViewPreloadSizeProvider<>();
        IconPreloadProvider modelProvider = new IconPreloadProvider();
        RecyclerViewPreloader<VaultEntry> preloader = new RecyclerViewPreloader<>(Glide.with(this), modelProvider, _preloadSizeProvider, 10);
        _recyclerView.addOnScrollListener(preloader);

        GridLayoutManager layoutManager = new GridLayoutManager(requireContext(), 1);
        layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                if (layoutManager.getSpanCount() > 1
                        && (_adapter.isPositionFooter(position)
                        || _adapter.isPositionErrorCard(position)
                        || _adapter.isPositionFolderHeader(position)
                        || _adapter.isPositionFolderLink(position)
                        || _adapter.isPositionAddRow(position))) {
                    return layoutManager.getSpanCount();
                }

                return 1;
            }
        });
        _recyclerView.setLayoutManager(layoutManager);
        _touchCallback = new SimpleItemTouchHelperCallback(_adapter);
        _touchHelper = new ItemTouchHelper(_touchCallback);
        _touchHelper.attachToRecyclerView(_recyclerView);
        _recyclerView.setAdapter(_adapter);
        // OTP Valid: the rounded corners of a group depend on the neighbouring rows. When rows
        // are added or removed, the rows next to them must get their shape recalculated too,
        // otherwise e.g. the old last row keeps its rounded bottom after an import.
        _adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onChanged() {
                invalidateGroupShapes();
            }

            @Override
            public void onItemRangeInserted(int positionStart, int itemCount) {
                invalidateGroupShapes();
            }

            @Override
            public void onItemRangeRemoved(int positionStart, int itemCount) {
                invalidateGroupShapes();
            }

            @Override
            public void onItemRangeMoved(int fromPosition, int toPosition, int itemCount) {
                invalidateGroupShapes();
            }
        });

        _refresher = new UiRefresher(new UiRefresher.Listener() {
            @Override
            public void onRefresh() {
                refresh(false);
                 _vibrationHelper.vibratePattern(getContext(), VibrationPatterns.REFRESH_CODE);
            }

            @Override
            public void onExpiring() {
                _vibrationHelper.vibratePattern(getContext(), VibrationPatterns.EXPIRING);
            }

            @Override
            public long getMillisTillNextRefresh() {
                return TotpInfo.getMillisTillNextRotation(_adapter.getMostFrequentPeriod());
            }

            @Override
            public long getPeriodMillis() {
                return _adapter.getMostFrequentPeriod() * 1000L;
            }
        });

        final int rvInitialPaddingLeft = _recyclerView.getPaddingLeft();
        final int rvInitialPaddingTop = _recyclerView.getPaddingTop();
        final int rvInitialPaddingRight = _recyclerView.getPaddingRight();
        final int rvInitialPaddingBottom = _recyclerView.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(_recyclerView, (targetView, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            // left and right padding seems to be handled by fitsSystemWindows="true" on the CoordinatorLayout in activity_main.xml
            targetView.setPadding(
                    rvInitialPaddingLeft,
                    rvInitialPaddingTop,
                    rvInitialPaddingRight,
                    rvInitialPaddingBottom + insets.bottom
            );
            return WindowInsetsCompat.CONSUMED;
        });

        _emptyStateView = view.findViewById(R.id.vEmptyList);
        _noResultsView = view.findViewById(R.id.vNoResults);
        return view;
    }

    public void setPreloadView(View view) {
        _preloadSizeProvider.setView(view);
    }

    public int getScrollPosition() {
        return ((LinearLayoutManager) _recyclerView.getLayoutManager()).findFirstVisibleItemPosition();
    }

    public void scrollToPosition(int position) {
        _recyclerView.getLayoutManager().scrollToPosition(position);
    }

    @Override
    public void onDestroyView() {
        _refresher.destroy();
        super.onDestroyView();
    }

    public void onRefreshStop() {
        _refresher.stop();
    }

    public void onRefreshStart() {
        if (_adapter.getMostFrequentPeriod() != -1){
            _refresher.start();
        }
    }

    public void setGroups(Collection<VaultGroup> groups) {
        _adapter.setGroups(groups);
        updateDividerDecoration();
    }

    public void setFolderView(boolean folderView, Set<String> collapsedFolders) {
        _adapter.setFolderView(folderView);
        _adapter.setCollapsedFolders(collapsedFolders);
    }

    public void setGroupFilter(Set<UUID> groups) {
        _adapter.setGroupFilter(groups);
        _touchCallback.setIsLongPressDragEnabled(_adapter.isDragAndDropAllowed());
        updateEmptyState();
        updateDividerDecoration();
    }

    public void setIsLongPressDragEnabled(boolean enabled) {
        _touchCallback.setIsLongPressDragEnabled(enabled && _adapter.isDragAndDropAllowed());
    }

    public void setCopyBehavior(CopyBehavior copyBehavior) {
        _adapter.setCopyBehavior(copyBehavior);
    }

    public void setHapticOnCopy(boolean hapticOnCopy) {
        _adapter.setHapticOnCopy(hapticOnCopy);
    }

    public void setSearchBehaviorMask(int searchBehaviorMask) {
        _adapter.setSearchBehaviorMask(searchBehaviorMask);
    }

    public List<VaultEntry> selectAllEntries() {
        return _adapter.selectAllEntries();
    }

    public void setActionModeState(boolean enabled, VaultEntry entry) {
        _touchCallback.setSelectedEntry(entry);
        _touchCallback.setIsLongPressDragEnabled(enabled && _adapter.isDragAndDropAllowed());

        if (enabled) {
            _adapter.addSelectedEntry(entry);
        } else {
            _adapter.deselectAllEntries();
        }
    }

    public void setSortCategory(SortCategory sortCategory, boolean apply) {
        _adapter.setSortCategory(sortCategory, apply);
        _touchCallback.setIsLongPressDragEnabled(_adapter.isDragAndDropAllowed());
        updateDividerDecoration();
    }

    public void setUsageCounts(Map<UUID, Integer> usageCounts) {
        _adapter.setUsageCounts(usageCounts);
    }

    public Map<UUID, Integer> getUsageCounts() {
        return _adapter.getUsageCounts();
    }

    public void setLastUsedTimestamps(Map<UUID, Long> lastUsedTimestamps) {
        _adapter.setLastUsedTimestamps(lastUsedTimestamps);
    }

    public Map<UUID, Long> getLastUsedTimestamps() {
        return  _adapter.getLastUsedTimestamps();
    }

    public void setSearchFilter(String search) {
        _adapter.setSearchFilter(search);
        applyViewMode();
        _touchCallback.setIsLongPressDragEnabled(_adapter.isDragAndDropAllowed());
        updateEmptyState();
        updateDividerDecoration();
    }

    public void setSelectedEntry(VaultEntry entry) {
        _touchCallback.setSelectedEntry(entry);
    }

    public void setViewMode(ViewMode mode) {
        _preferredViewMode = mode;
        applyViewMode();
    }

    public ViewMode getViewMode() {
        return _preferredViewMode;
    }

    /**
     * Applies the view mode the user picked. The folder overview always stays a list, so
     * the grid is only used for the accounts in an opened folder (and for search results).
     */
    private void applyViewMode() {
        if (_preferredViewMode == null) {
            return;
        }

        ViewMode mode = _preferredViewMode;
        if (mode == ViewMode.GRID && _adapter.isOverviewShown()) {
            mode = ViewMode.LIST;
        }

        boolean changed = _viewMode != null && _viewMode != mode;
        _viewMode = mode;
        updateDividerDecoration();
        _adapter.setViewMode(_viewMode);
        if (_viewMode == ViewMode.TILES || _viewMode == ViewMode.GRID) {
            _touchCallback.setDragFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT);
        } else {
            _touchCallback.setDragFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN);
        }
        _touchCallback.setSwipeEnabled(_viewMode == ViewMode.LIST);

        ((GridLayoutManager)_recyclerView.getLayoutManager()).setSpanCount(getSpanCount(_viewMode));
        if (changed) {
            // The entries need other layouts, so they have to be bound again
            _adapter.notifyDataSetChanged();
        }
    }

    private int getSpanCount(ViewMode mode) {
        if (mode == ViewMode.GRID && getResources().getConfiguration().screenWidthDp >= 600) {
            return 3;
        }

        return mode.getSpanCount();
    }

    public void startDrag(RecyclerView.ViewHolder viewHolder) {
        _touchHelper.startDrag(viewHolder);
    }

    public void refresh(boolean hard) {
        if (_showProgress) {
            _progressBar.restart();
        }

        _adapter.refresh(hard);
    }

    public void setListener(Listener listener) {
        _listener = listener;
    }

    @Override
    public void onEntryClick(VaultEntry entry) {
        if (_listener != null) {
            _listener.onEntryClick(entry);
        }
    }

    public void onEntrySheet(VaultEntry entry) {
        if (_listener != null) {
            _listener.onEntrySheet(entry);
        }
    }

    public boolean onLongEntryClick(VaultEntry entry) {
        if (_listener != null) {
            _listener.onLongEntryClick(entry);
        }
        return true;
    }

    @Override
    public void onEntryMove(VaultEntry entry1, VaultEntry entry2) {
        if (_listener != null) {
            _listener.onEntryMove(entry1, entry2);
        }
    }

    @Override
    public void onEntryDrop(VaultEntry entry) {
        if (_listener != null) {
            _listener.onEntryDrop(entry);
        }
    }

    @Override
    public void onEntryChange(VaultEntry entry) {
        if (_listener != null) {
            _listener.onEntryChange(entry);
        }
    }

    @Override
    public void onEntryCopy(VaultEntry entry) {
        if (_listener != null) {
            _listener.onEntryCopy(entry);
        }
    }

    @Override
    public void onSelect(VaultEntry entry) {
        if (_listener != null) {
            _listener.onSelect(entry);
        }
    }

    @Override
    public void onDeselect(VaultEntry entry) {
        if (_listener != null) {
            _listener.onDeselect(entry);
        }
    }

    @Override
    public void onPeriodUniformityChanged(boolean isUniform, int period) {
        setShowProgress(isUniform);
        if (_showProgress) {
            // In list mode every entry has its own countdown ring, so the bar on top is hidden
            _progressBar.setVisibility(_viewMode.isListStyle() ? View.GONE : View.VISIBLE);
            _progressBar.setPeriod(period);
            _progressBar.start();
            onRefreshStart();
        } else {
            _progressBar.setVisibility(View.GONE);
            _progressBar.stop();
            onRefreshStop();
        }
    }

    @Override
    public void onFolderCollapseChanged(Set<String> collapsedFolders) {
        if (_listener != null) {
            _listener.onSaveCollapsedFolders(collapsedFolders);
        }
    }

    @Override
    public void onFolderOpen(FolderListBuilder.FolderLink link) {
        if (_listener != null) {
            _listener.onFolderOpen(link);
        }
    }

    @Override
    public void onFolderLongClick(FolderListBuilder.FolderLink link) {
        if (_listener != null) {
            _listener.onFolderLongClick(link);
        }
    }

    @Override
    public void onSupportClick() {
        if (_listener != null) {
            _listener.onSupportClick();
        }
    }

    @Override
    public void onSupportClose() {
        if (_listener != null) {
            _listener.onSupportClose();
        }
    }

    public void setShowSupportHint(boolean show) {
        _adapter.setShowSupportHint(show);
    }

    @Override
    public void onAddClick(boolean inOverview) {
        if (_listener != null) {
            _listener.onAddClick(inOverview);
        }
    }

    @Override
    public void onEntrySwiped(VaultEntry entry, boolean toRight) {
        if (_listener != null) {
            _listener.onEntrySwiped(entry, toRight);
        }
    }

    public void setOverviewGroups(Collection<VaultGroup> groups) {
        _adapter.setOverviewGroups(groups);
    }

    /**
     * OTP Valid: opens a folder (or the overview) as a new page: the rows are replaced at once,
     * from the top, and the list fades in briefly.
     */
    public void showFolder(@NonNull Set<UUID> groups, boolean showOverview) {
        _recyclerView.stopScroll();
        RecyclerView.ItemAnimator animator = _recyclerView.getItemAnimator();
        if (animator != null) {
            animator.endAnimations();
            // the old rows must not fade out over the new page, see EntryAdapter.showFolder
            _recyclerView.setItemAnimator(null);
            _recyclerView.post(() -> _recyclerView.post(() -> _recyclerView.setItemAnimator(animator)));
        }
        _adapter.showFolder(groups, showOverview);
        applyViewMode();
        _touchCallback.setIsLongPressDragEnabled(_adapter.isDragAndDropAllowed());
        updateEmptyState();
        scrollToPosition(0);

        _recyclerView.animate().cancel();
        _recyclerView.setAlpha(0f);
        _recyclerView.animate().alpha(1f).setDuration(150).start();
    }

    public void setShowOverview(boolean showOverview) {
        _adapter.setShowOverview(showOverview);
        applyViewMode();
        updateEmptyState();
    }

    public boolean isOverviewShown() {
        return _adapter.isOverviewShown();
    }

    @Override
    public void onListChange() {
        if (_listener != null) {
            _listener.onListChange();
        }
    }

    public void setCodeGroupSize(Preferences.CodeGrouping codeGrouping) {
        _adapter.setCodeGroupSize(codeGrouping);
    }

    public void setAccountNamePosition(AccountNamePosition accountNamePosition) {
        _adapter.setAccountNamePosition(accountNamePosition);
    }

    public void setOnlyShowNecessaryAccountNames(boolean onlyShowNecessaryAccountNames) {
        _adapter.setOnlyShowNecessaryAccountNames(onlyShowNecessaryAccountNames);
    }

    public void setShowIcon(boolean showIcon) {
        _adapter.setShowIcon(showIcon);
    }

    public void setShowNextCode(boolean showNextCode) {
        _adapter.setShowNextCode(showNextCode);
    }

    public void setShowExpirationState(boolean showExpirationState) {
        _adapter.setShowExpirationState(showExpirationState);
    }

    public void setHighlightEntry(boolean highlightEntry) {
        _adapter.setHighlightEntry(highlightEntry);
    }

    public void setPauseFocused(boolean pauseFocused) {
        _adapter.setPauseFocused(pauseFocused);
    }

    public void setTapToReveal(boolean tapToReveal) {
        _adapter.setTapToReveal(tapToReveal);
    }

    public void setTapToRevealTime(int number) {
        _adapter.setTapToRevealTime(number);
    }

    public void setErrorCardInfo(ErrorCardInfo info) {
        _adapter.setErrorCardInfo(info);
    }

    @SuppressLint("ClickableViewAccessibility")
    public void onEntryAdded(VaultEntry entry) {
        int position = _adapter.getEntryPosition(entry);
        if (position < 0) {
            return;
        }

        LinearLayoutManager layoutManager = (LinearLayoutManager) _recyclerView.getLayoutManager();
        if ((_recyclerView.canScrollVertically(1) && position > layoutManager.findLastCompletelyVisibleItemPosition())
                || (_recyclerView.canScrollVertically(-1) && position < layoutManager.findFirstCompletelyVisibleItemPosition())) {
            boolean smoothScroll = !AnimationsHelper.Scale.TRANSITION.isZero(requireContext());
            RecyclerView.OnScrollListener scrollListener = new RecyclerView.OnScrollListener() {
                private void handleScroll() {
                    _recyclerView.removeOnScrollListener(this);
                    _recyclerView.setOnTouchListener(null);
                    tempHighlightEntry(entry);
                }

                @Override
                public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                    if (smoothScroll && newState == RecyclerView.SCROLL_STATE_IDLE) {
                        handleScroll();
                    }
                }

                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    if (!smoothScroll) {
                        handleScroll();
                    }
                }
            };
            _recyclerView.addOnScrollListener(scrollListener);
            _recyclerView.setOnTouchListener((v, event) -> {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    _recyclerView.removeOnScrollListener(scrollListener);
                    _recyclerView.stopScroll();
                    _recyclerView.setOnTouchListener(null);
                }

                return false;
            });
            // We can't easily control the speed of the smooth scroll animation, but we
            // can at least disable it if animations are disabled
            if (smoothScroll) {
                _recyclerView.smoothScrollToPosition(position);
            } else {
                _recyclerView.scrollToPosition(position);
            }
        } else {
            tempHighlightEntry(entry);
        }
    }

    public void tempHighlightEntry(VaultEntry entry) {
        _adapter.setTempHighlightEntry(true);

        final int secondsToFocus = 3;
        _adapter.focusEntry(entry, secondsToFocus);
    }

    public void setEntries(Collection<VaultEntry> entries) {
        _adapter.setEntries(new ArrayList<>(entries));
        updateEmptyState();
    }

    public void clearEntries() {
        _adapter.clearEntries();
        updateEmptyState();
    }

    public void runEntriesAnimation() {
        LayoutAnimationController animationController = AnimationsHelper.loadScaledLayoutAnimation(requireContext(), R.anim.layout_animation_fall_down);

        _recyclerView.setLayoutAnimation(animationController);
        _recyclerView.scheduleLayoutAnimation();
    }

    private void setShowProgress(boolean showProgress) {
        _showProgress = showProgress;
        updateDividerDecoration();
    }

    private void invalidateGroupShapes() {
        _recyclerView.post(() -> {
            if (!_recyclerView.isComputingLayout() && _recyclerView.getItemDecorationCount() > 0) {
                _recyclerView.invalidateItemDecorations();
            }
        });
    }

    private void updateDividerDecoration() {
        if (_itemDecoration != null) {
            _recyclerView.removeItemDecoration(_itemDecoration);
        }

        float offset = _viewMode.getItemOffset();
        if (_viewMode == ViewMode.LIST) {
            _itemDecoration = new GroupedListItemDecoration();
        } else if (_viewMode == ViewMode.GRID) {
            _itemDecoration = new GridSpaceItemDecoration();
        } else if (_viewMode == ViewMode.TILES) {
            _itemDecoration = new TileSpaceItemDecoration(offset);
        } else {
            _itemDecoration = new VerticalSpaceItemDecoration(offset);
        }

        _recyclerView.addItemDecoration(_itemDecoration);
    }

    private void updateEmptyState() {
        // OTP Valid: a search without any match shows a calm "no results" state
        boolean noResults = !Strings.isNullOrEmpty(_adapter.getSearchFilter()) && _adapter.getShownEntriesCount() == 0;
        _noResultsView.setVisibility(noResults ? View.VISIBLE : View.GONE);
        if (noResults) {
            _recyclerView.setVisibility(View.GONE);
            _emptyStateView.setVisibility(View.GONE);
            return;
        }

        // With folder navigation, the overview and every folder always have rows to
        // show (at least the "add" row), so the list itself acts as the empty state
        if (_adapter.getShownEntriesCount() > 0 || _adapter.isFolderView()) {
            _recyclerView.setVisibility(View.VISIBLE);
            _emptyStateView.setVisibility(View.GONE);
        } else {
            if (Strings.isNullOrEmpty(_adapter.getSearchFilter())) {
                _recyclerView.setVisibility(View.GONE);
                _emptyStateView.setVisibility(View.VISIBLE);
            }
        }
    }

    public interface Listener {
        void onEntryClick(VaultEntry entry);
        void onEntryMove(VaultEntry entry1, VaultEntry entry2);
        void onEntryDrop(VaultEntry entry);
        void onEntryChange(VaultEntry entry);
        void onEntryCopy(VaultEntry entry);
        void onLongEntryClick(VaultEntry entry);
        void onEntrySheet(VaultEntry entry);
        void onScroll(int dx, int dy);
        void onSelect(VaultEntry entry);
        void onDeselect(VaultEntry entry);
        void onListChange();
        void onSaveGroupFilter(Set<UUID> groupFilter);
        void onSaveCollapsedFolders(Set<String> collapsedFolders);
        void onEntryListTouch();
        void onFolderOpen(FolderListBuilder.FolderLink link);
        void onFolderLongClick(FolderListBuilder.FolderLink link);
        void onAddClick(boolean inOverview);
        void onSupportClick();
        void onSupportClose();
        void onEntrySwiped(VaultEntry entry, boolean toRight);
    }

    /**
     * OTP Valid: the position the item decorations work with. Right after the list changed
     * (opening or leaving a folder), RecyclerView lays out the new rows before their adapter
     * position is known again. The decorations then returned no offsets at all, so for one
     * frame the cards lost their side margins and were drawn wider. The layout position is
     * the position the row is being laid out at, so it is the right one here.
     */
    private int getDecorPosition(@NonNull RecyclerView parent, @NonNull View view) {
        int position = parent.getChildAdapterPosition(view);
        if (position == NO_POSITION) {
            position = parent.getChildLayoutPosition(view);
        }
        return position >= 0 && position < _adapter.getItemCount() ? position : NO_POSITION;
    }

    private class VerticalSpaceItemDecoration extends RecyclerView.ItemDecoration {
        private final int _offset;
        private final ShapeAppearanceModel _defaultShapeModel;

        private VerticalSpaceItemDecoration(float offset) {
            _offset = MetricsHelper.convertDpToPixels(requireContext(), offset);

            int shapeAppearanceId = getStyledAttrs(R.style.Widget_Aegis_EntryCardView,
                    com.google.android.material.R.attr.shapeAppearance);

            _defaultShapeModel = ShapeAppearanceModel.builder(
                    requireContext(), shapeAppearanceId, 0).build();
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            int adapterPosition = getDecorPosition(parent, view);
            if (adapterPosition == NO_POSITION) {
                return;
            }

            // The error card and the footer always have a top and bottom margin
            if (_adapter.isPositionErrorCard(adapterPosition)) {
                outRect.top = _viewMode == ViewMode.COMPACT ? _offset * 4 : _offset;
                outRect.bottom = _offset;
                return;
            }
            if (_adapter.isPositionFooter(adapterPosition)) {
                outRect.top = _offset * 2;
                outRect.bottom = _offset;
                return;
            }

            if (_adapter.isFolderView()) {
                getFolderItemOffsets(outRect, view, adapterPosition);
                return;
            }

            int entryIndex = _adapter.translateEntryPosToIndex(adapterPosition);
            // The first entry should have a top margin, but only if the error card is not shown
            if (entryIndex == 0 && !_adapter.isErrorCardShown()) {
                outRect.top = _offset;
            }

            // Only non-favorite entries have a bottom margin, except for the final favorite entry
            int totalFavorites = _adapter.getShownFavoritesCount();
            if (totalFavorites == 0
                    || (entryIndex < _adapter.getShownEntriesCount() && !_adapter.getEntryAtPosition(adapterPosition).isFavorite())
                    || totalFavorites == entryIndex + 1) {
                outRect.bottom = _offset;
            }

            // The last entry should never have a bottom margin
            if (_adapter.getShownEntriesCount() == entryIndex + 1) {
                outRect.bottom = 0;
            }

            decorateFavoriteEntries((MaterialCardView) view, parent);
        }

        private void getFolderItemOffsets(@NonNull Rect outRect, @NonNull View view, int adapterPosition) {
            if (_adapter.isPositionFolderHeader(adapterPosition)) {
                // Give every folder except the first one some room above its header
                boolean isFirst = adapterPosition == 0
                        || (adapterPosition == 1 && _adapter.isErrorCardShown());
                outRect.top = isFirst ? _offset : _offset * 3;
                outRect.bottom = _offset;
                return;
            }

            outRect.bottom = _offset;
            if (view instanceof MaterialCardView) {
                MaterialCardView card = (MaterialCardView) view;
                card.setShapeAppearanceModel(_defaultShapeModel);
                card.setClipToOutline(true);
            }
        }

        private void decorateFavoriteEntries(@NonNull MaterialCardView view, @NonNull RecyclerView parent) {
            int adapterPosition = getDecorPosition(parent, view);
            int entryIndex = _adapter.translateEntryPosToIndex(adapterPosition);
            int totalFavorites = _adapter.getShownFavoritesCount();

            ShapeAppearanceModel.Builder builder = _defaultShapeModel.toBuilder();
            if (entryIndex < totalFavorites) {
                if ((entryIndex == 0 && totalFavorites > 1) || (entryIndex < (totalFavorites - 1))) {
                    builder.setBottomLeftCorner(CornerFamily.ROUNDED, 0);
                    builder.setBottomRightCorner(CornerFamily.ROUNDED, 0);
                }
                if (entryIndex > 0) {
                    builder.setTopLeftCorner(CornerFamily.ROUNDED, 0);
                    builder.setTopRightCorner(CornerFamily.ROUNDED, 0);
                }
            }

            view.setShapeAppearanceModel(builder.build());
            view.setClipToOutline(true);
        }

        private int getStyledAttrs(@StyleRes int styleId, @AttrRes int attrId) {
            TypedArray cardAttrs = null;
            try {
                cardAttrs = requireContext().obtainStyledAttributes(styleId, new int[]{attrId});
                TypedValue value = new TypedValue();
                cardAttrs.getValue(0, value);
                return value.data;
            } finally {
                if (cardAttrs != null) {
                    cardAttrs.recycle();
                }
            }
        }
    }

    /**
     * OTP Valid: stacks the rows of ViewMode.LIST into rounded groups (one per folder, or
     * favorites and the rest when the folder view is off) with thin dividers between rows.
     */
    private class GroupedListItemDecoration extends RecyclerView.ItemDecoration {
        private final int _cornerRadius;
        private final int _groupGap;
        private final int _edgeGap;
        private final int _headerGap;
        private final int _sideInset;
        private final int _dividerInset;
        private final int _dividerHeight;
        private final Paint _dividerPaint;

        private GroupedListItemDecoration() {
            _cornerRadius = MetricsHelper.convertDpToPixels(requireContext(), 14);
            _groupGap = MetricsHelper.convertDpToPixels(requireContext(), 20);
            _edgeGap = MetricsHelper.convertDpToPixels(requireContext(), 8);
            _headerGap = MetricsHelper.convertDpToPixels(requireContext(), 2);
            _sideInset = MetricsHelper.convertDpToPixels(requireContext(), 8);
            // Divider starts below the text, next to the monogram (14 + 32 + 12 dp)
            _dividerInset = MetricsHelper.convertDpToPixels(requireContext(), 58);
            _dividerHeight = Math.max(1, Math.round(getResources().getDisplayMetrics().density * 0.75f));
            _dividerPaint = new Paint();
            _dividerPaint.setColor(MaterialColors.getColor(requireContext(),
                    com.google.android.material.R.attr.colorOutlineVariant, Color.DKGRAY));
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            int position = getDecorPosition(parent, view);
            if (position == NO_POSITION) {
                return;
            }

            outRect.left = _sideInset;
            outRect.right = _sideInset;

            if (_adapter.isPositionErrorCard(position)) {
                outRect.top = _edgeGap;
                outRect.bottom = _edgeGap;
                return;
            }
            if (_adapter.isPositionFooter(position)) {
                outRect.top = _groupGap;
                return;
            }
            if (_adapter.isPositionFolderHeader(position)) {
                outRect.top = isFirstItem(position) ? 0 : _groupGap - _edgeGap;
                outRect.bottom = _headerGap;
                return;
            }

            boolean first = isFirstInGroup(position);
            boolean last = isLastInGroup(position);
            if (first && !(position > 0 && _adapter.isPositionFolderHeader(position - 1))) {
                outRect.top = isFirstItem(position) ? _edgeGap : _groupGap;
            }

            if (view instanceof MaterialCardView) {
                ShapeAppearanceModel.Builder builder = ShapeAppearanceModel.builder()
                        .setAllCorners(CornerFamily.ROUNDED, 0);
                if (first) {
                    builder.setTopLeftCorner(CornerFamily.ROUNDED, _cornerRadius);
                    builder.setTopRightCorner(CornerFamily.ROUNDED, _cornerRadius);
                }
                if (last) {
                    builder.setBottomLeftCorner(CornerFamily.ROUNDED, _cornerRadius);
                    builder.setBottomRightCorner(CornerFamily.ROUNDED, _cornerRadius);
                }

                MaterialCardView card = (MaterialCardView) view;
                card.setShapeAppearanceModel(builder.build());
                card.setClipToOutline(true);
            }
        }

        @Override
        public void onDrawOver(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            boolean rtl = parent.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int baseAlpha = Color.alpha(_dividerPaint.getColor());

            // A row that is dragged floats above the list: the dividers of the other rows
            // must not be drawn over it, and it has no divider of its own while it moves
            c.save();
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (isDragged(child)) {
                    float left = child.getLeft() + child.getTranslationX();
                    float top = child.getTop() + child.getTranslationY();
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        c.clipOutRect(left, top, left + child.getWidth(), top + child.getHeight());
                    } else {
                        c.clipRect(left, top, left + child.getWidth(), top + child.getHeight(), Region.Op.DIFFERENCE);
                    }
                }
            }

            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                int position = parent.getChildAdapterPosition(child);
                if (position == NO_POSITION || !isEntry(position) || isFirstInGroup(position) || isDragged(child)) {
                    continue;
                }

                float top = child.getTop() + child.getTranslationY();
                float left = child.getLeft() + child.getTranslationX() + (rtl ? 0 : _dividerInset);
                float right = child.getRight() + child.getTranslationX() - (rtl ? _dividerInset : 0);
                _dividerPaint.setAlpha((int) (baseAlpha * child.getAlpha()));
                c.drawRect(left, top, right, top + _dividerHeight, _dividerPaint);
            }
            _dividerPaint.setAlpha(baseAlpha);
            c.restore();
        }

        private boolean isDragged(View child) {
            return child.getTranslationY() != 0 && child.getTranslationX() == 0;
        }

        private boolean isEntry(int position) {
            return position >= 0 && position < _adapter.getItemCount()
                    && !_adapter.isPositionErrorCard(position)
                    && !_adapter.isPositionFooter(position)
                    && !_adapter.isPositionFolderHeader(position);
        }

        private boolean isFirstItem(int position) {
            return position == 0 || (position == 1 && _adapter.isErrorCardShown());
        }

        private boolean isFirstInGroup(int position) {
            return !isEntry(position - 1) || startsNewGroup(position - 1, position);
        }

        private boolean isLastInGroup(int position) {
            return !isEntry(position + 1) || startsNewGroup(position, position + 1);
        }

        private boolean startsNewGroup(int previous, int next) {
            // The "add" row is a card of its own
            if (_adapter.isPositionAddRow(previous) || _adapter.isPositionAddRow(next)) {
                return true;
            }

            if (_adapter.isFolderView()) {
                return false;
            }

            VaultEntry a = _adapter.getEntryAtPosition(previous);
            VaultEntry b = _adapter.getEntryAtPosition(next);
            return a != null && b != null && a.isFavorite() != b.isFavorite();
        }
    }

    /**
     * OTP Valid: even gaps between the cards of ViewMode.GRID. Rows that span the full
     * width (headers, the "add" row, the footer) keep the side insets of the list.
     */
    private class GridSpaceItemDecoration extends RecyclerView.ItemDecoration {
        private final int _gap;
        private final int _footerGap;
        private final int _cornerRadius;

        private GridSpaceItemDecoration() {
            _gap = MetricsHelper.convertDpToPixels(requireContext(), 8);
            _footerGap = MetricsHelper.convertDpToPixels(requireContext(), 20);
            _cornerRadius = MetricsHelper.convertDpToPixels(requireContext(), 14);
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            int position = getDecorPosition(parent, view);
            if (position == NO_POSITION) {
                return;
            }

            GridLayoutManager.LayoutParams params = (GridLayoutManager.LayoutParams) view.getLayoutParams();
            int spanCount = ((GridLayoutManager) parent.getLayoutManager()).getSpanCount();
            int spanIndex = params.getSpanIndex();
            int spanSize = params.getSpanSize();

            // Splits the gaps so that every card gets the same width
            outRect.left = _gap - spanIndex * _gap / spanCount;
            outRect.right = (spanIndex + spanSize) * _gap / spanCount;
            outRect.top = _adapter.isPositionFooter(position) ? _footerGap : _gap;

            if (view instanceof MaterialCardView) {
                // Cards may come from the grouped list with only some corners rounded
                ((MaterialCardView) view).setShapeAppearanceModel(ShapeAppearanceModel.builder()
                        .setAllCorners(CornerFamily.ROUNDED, _cornerRadius)
                        .build());
            }
        }
    }

    private class TileSpaceItemDecoration extends RecyclerView.ItemDecoration {
        private final int _offset;

        private TileSpaceItemDecoration(float offset) {
            _offset = MetricsHelper.convertDpToPixels(requireContext(), offset);
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            int adapterPosition = getDecorPosition(parent, view);
            if (adapterPosition == NO_POSITION) {
                return;
            }

            outRect.left = _offset;
            outRect.right = _offset;
            outRect.top = _offset;
            outRect.bottom = _offset;

            if (_adapter.isPositionErrorCard(adapterPosition)
                    || (!_adapter.isFolderView() && isInFirstEntryRow(adapterPosition) && !_adapter.isErrorCardShown())
                    || _adapter.isPositionFolderHeader(adapterPosition)
                    || _adapter.isPositionFooter(adapterPosition)) {
                outRect.top *= 2;
            }
        }

        private boolean isInFirstEntryRow(int pos) {
            int index = _adapter.translateEntryPosToIndex(pos);
            return index >= 0 && index < _viewMode.getSpanCount();
        }
    }

    private class IconPreloadProvider implements ListPreloader.PreloadModelProvider<VaultEntry> {
        @NonNull
        @Override
        public List<VaultEntry> getPreloadItems(int position) {
            if (_adapter.getItemViewType(position) == R.layout.card_footer) {
                return Collections.emptyList();
            }

            if (_adapter.getItemViewType(position) == R.layout.card_error) {
                return Collections.emptyList();
            }

            VaultEntry entry = _adapter.getEntryAtPosition(position);
            if (entry == null || !entry.hasIcon()) {
                return Collections.emptyList();
            }

            return Collections.singletonList(entry);
        }

        @Nullable
        @Override
        public RequestBuilder<Drawable> getPreloadRequestBuilder(@NonNull VaultEntry entry) {
            RequestBuilder<Drawable> rb = Glide.with(EntryListView.this)
                    .load(entry.getIcon());
            return GlideHelper.setCommonOptions(rb, entry.getIcon().getType());
        }
    }
}
