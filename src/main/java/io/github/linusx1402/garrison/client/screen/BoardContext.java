package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.BoardViewPayload;
import java.util.UUID;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * What the board pages share: the newest snapshot, the layout box of the content, the state that survives a
 * rebuild (selections, typed names) and the ways to act. One instance lives as long as the {@link BoardScreen}.
 */
final class BoardContext {
    static final String K = "screen.guardvillagersgarrison.board.";

    private final BoardScreen screen;
    BoardViewPayload view;
    Integer selectedGuard;
    /** A member that is not loaded, selected for its read-only detail. Only one of the two selections is set. */
    UUID selectedUnloaded;
    /** The desk list's filter, name search and the sections folded shut; they live while the screen is open. */
    io.github.linusx1402.garrison.client.RowFilter.Filter guardFilter = io.github.linusx1402.garrison.client.RowFilter.Filter.ALL;
    String guardSearch = "";
    final java.util.Set<String> guardSectionsFolded = new java.util.HashSet<>();
    UUID selectedTerritory;
    final GuardPanel.State guardState = new GuardPanel.State();
    String createName = "";
    String renameName = "";
    String trustName = "";
    /** The Players page tab, the name typed for a settlement list, and the Transfer picker (open, chosen player). */
    BoardPlayersPage.Tab playersTab = BoardPlayersPage.Tab.WHITELIST;
    String listName = "";
    boolean transferOpen;
    java.util.UUID transferPick;
    /** The Settlement page's rename field; null until the page first shows the current name. */
    String settlementName;
    /** The settlement name the rename field was last filled from, to notice when a rename changes it. */
    String shownSettlementName;
    boolean confirmDelete;
    /** The Settlement page's dissolve confirmation is showing. */
    boolean confirmDissolve;
    /** The Settlement page's abandon confirmation is showing. */
    boolean confirmAbandon;
    /** The post or route whose name is being edited in the Territories list, its text, and the route waiting for a delete confirmation. */
    UUID renaming;
    /** The marked place whose row is expanded in the Territories details (one at a time). */
    UUID expandedPlace;
    /** The place whose "Assign guard" picker shows in the Territories details; null when the details show. */
    PlaceGuards.Target picker;
    /** The details scroll before the picker opened; restored on cancel and pick. */
    int pickerScroll;
    /** Marked-place groups ("areas", "posts", "routes") the viewer folded; all open at first. */
    final java.util.Set<String> markedClosed = new java.util.HashSet<>();
    String renameEntry = "";
    UUID confirmRoute;
    /** The help page's open sections. All folded at first. */
    final io.github.linusx1402.garrison.client.screen.help.HelpState helpState = new io.github.linusx1402.garrison.client.screen.help.HelpState();
    /** The territory map's terrain image: lives with the screen, closed in {@code removed()}. */
    final io.github.linusx1402.garrison.client.screen.map.MapTerrain terrain = new io.github.linusx1402.garrison.client.screen.map.MapTerrain();
    /** The territory map's zoom and pan: survives rebuilds, falls back to the fit when the selection changes. */
    final io.github.linusx1402.garrison.client.screen.map.MapZoom mapZoom = new io.github.linusx1402.garrison.client.screen.map.MapZoom();

    /** The Land page's marks, map position and zoom, and the confirmation states: survive rebuilds and snapshot refreshes. */
    io.github.linusx1402.garrison.client.screen.map.LandSelection landSelection;
    final io.github.linusx1402.garrison.client.screen.map.LandView landView = new io.github.linusx1402.garrison.client.screen.map.LandView();
    /** Apply was sent and the server has not answered yet. */
    boolean landApplying;
    /** The upgrade button asked for its confirmation click. */
    boolean confirmUpgrade;

    /** Clears the marks (Reset, a successful Apply); the map keeps its position and zoom. */
    void clearLandMarks() {
        landSelection = null;
    }

    BoardContext(BoardScreen screen, BoardViewPayload view) {
        this.screen = screen;
        this.view = view;
    }

    /** Only an owned settlement has a Players page (its lists); the board hides the card and the page otherwise. */
    boolean hasPlayersPage() {
        return io.github.linusx1402.garrison.rules.ClaimState.hasPlayersPage(snap().access().claim());
    }

    BoardSnapshot snap() {
        return view.snapshot();
    }

    /** The screen as widget host. */
    Host host() {
        return screen;
    }

    GarrisonScreen screen() {
        return screen;
    }

    void act(BoardAction action) {
        screen.send(new BoardActionPayload(view.boardPos(), action));
    }

    void send(CustomPacketPayload payload) {
        screen.send(payload);
    }

    void open(BoardScreen.Page page) {
        screen.open(page);
    }

    // ---- layout box of the content (screen pixels, before content scrolling)

    int x() {
        return screen.cx;
    }

    int w() {
        return screen.cw;
    }

    int top() {
        return screen.contentTop;
    }

    int listW() {
        return w() * 38 / 100;
    }

    int detailX() {
        return x() + listW() + 6;
    }

    int detailW() {
        return w() - listW() - 6;
    }
}
