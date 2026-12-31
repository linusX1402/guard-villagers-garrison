package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.preview.PreviewSubject;
import io.github.linusx1402.garrison.naming.GuardGender;
import io.github.linusx1402.garrison.naming.GuardText;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.GuardStatus;
import io.github.linusx1402.garrison.network.PersonalRow;
import io.github.linusx1402.garrison.network.RideInfo;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.rules.RecruitRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The confirm page for recruiting and for dismissing (releasing) a guard: a large preview of everybody involved (guard,
 * mount, both riders of a camel), the names with front or back, and the price and slots (recruit) or the warning (dismiss).
 * Nothing is sent before the confirm button. Used by {@link GuardPanel} (desk and guard screen); the Personal Guards screen
 * builds its {@link Input} from a {@link PersonalRow}.
 */
final class RecruitPage {
    private static final String K = "screen.guardvillagersgarrison.guard.";

    enum Mode { RECRUIT, DISMISS }

    /** One guard on the page. {@code seat}: front/back only when two guards share a mount, else null. */
    record Rider(String label, float health, float maxHealth, Boolean front) {}

    /**
     * What the page shows. {@code riders} is listed front seat first. {@code cost}/{@code emeralds}: price and what the
     * viewer carries (recruit only). {@code slotsUsed}/{@code slotsCap}: personal guards now and the limit (recruit only).
     * {@code offerOk}: the server's offer is possible (recruit); the button also needs the emeralds.
     */
    record Input(Mode mode, Optional<PreviewSubject> preview, List<Rider> riders, Optional<MountKind> mount, GuardGender gender,
                 int cost, int emeralds, int slotsUsed, int slotsCap, boolean offerOk) {
        boolean pair() {
            return riders.size() > 1;
        }

        /** The price turns red and Recruit stays off when the viewer cannot pay. */
        boolean affordable() {
            return emeralds >= cost;
        }

        boolean canConfirm() {
            return mode == Mode.DISMISS || offerOk && affordable();
        }

        /** "2/5": the personal guards now. */
        String slotsNow() {
            return slotsUsed + "/" + slotsCap;
        }

        /** "4/5": the personal guards when everybody on the page is recruited. */
        String slotsAfter() {
            return (slotsUsed + riders.size()) + "/" + slotsCap;
        }

        /** The dismiss or recruit page of a desk entry or the guard's own screen. */
        static Input of(GuardEntry guard, Mode mode) {
            GuardStatus st = guard.status();
            Optional<RideInfo> ride = st.ride();
            List<Rider> riders = new ArrayList<>();
            Boolean front = ride.flatMap(RideInfo::partner).isPresent() ? ride.get().front() : null;
            riders.add(new Rider(GuardPanel.guardName(guard).getString(), guard.vitals().health(), guard.vitals().maxHealth(), front));
            ride.flatMap(RideInfo::partner).ifPresent(p -> riders.add(new Rider(GuardPanel.label(p.name(), 0), p.vitals().health(),
                    p.vitals().maxHealth(), !ride.get().front())));
            GuardStatus.RecruitOffer offer = st.recruit();
            return new Input(mode, Optional.of(GuardPreviewWidget.subjectOf(guard)), frontFirst(riders), ride.map(r -> r.mount().kind()),
                    guard.gender(), offer.cost(), offer.emeralds(), offer.used(), offer.slots(), offer.reason() == RecruitRules.Reason.OK);
        }

        /** The dismiss page of a Personal Guards row (the preview only exists for a loaded guard). */
        static Input of(PersonalRow row) {
            Optional<RideInfo> ride = row.ride();
            List<Rider> riders = new ArrayList<>();
            Boolean front = ride.flatMap(RideInfo::partner).isPresent() ? ride.get().front() : null;
            float hp = row.vitals().map(v -> v.health()).orElse(0F), max = row.vitals().map(v -> v.maxHealth()).orElse(0F);
            riders.add(new Rider(GuardPanel.label(row.name(), row.assignment().number()), hp, max, front));
            ride.flatMap(RideInfo::partner).ifPresent(p -> riders.add(new Rider(GuardPanel.label(p.name(), 0), p.vitals().health(),
                    p.vitals().maxHealth(), !ride.get().front())));
            return new Input(Mode.DISMISS, GuardPreviewWidget.subjectOf(row), frontFirst(riders), ride.map(r -> r.mount().kind()),
                    row.gender(), 0, 0, 0, 0, true);
        }

        private static List<Rider> frontFirst(List<Rider> riders) {
            if (riders.size() == 2 && Boolean.FALSE.equals(riders.get(0).front())) return List.of(riders.get(1), riders.get(0));
            return List.copyOf(riders);
        }
    }

    private RecruitPage() {}

    /**
     * Builds the page from y down and pins the buttons to the bottom. {@code confirm} runs for Recruit or Dismiss,
     * {@code cancel} for Cancel. @return the y below the scrolling part
     */
    static int build(Host host, int x, int y, int w, Input in, Runnable confirm, Runnable cancel) {
        Font font = host.font();
        boolean recruit = in.mode() == Mode.RECRUIT;
        String mode = recruit ? "recruit" : "dismiss";
        y = Ui.text(host, x, y, w, Component.translatable(K + mode + ".title" + (in.pair() ? "_pair" : "")).withStyle(net.minecraft.ChatFormatting.BOLD));
        if (in.preview().isPresent()) {
            int avail = host.contentBottom() - y;
            int h = Math.max(46, Math.min(120, avail * 45 / 100));
            host.add(new GuardPreviewWidget(x, y + 1, w, h, in.preview().get()).showSeatTags(in.pair()));
            y += h + 4;
        }
        for (Rider r : in.riders()) {
            Component seat = r.front() == null ? Component.empty()
                    : Component.translatable(K + "recruit.seat." + (r.front() ? "front" : "back")).append(Component.literal(": "));
            y = Ui.text(host, x, y, w, Component.empty().append(seat.copy().withStyle(net.minecraft.ChatFormatting.BOLD))
                    .append(Component.literal(r.label())).append(Component.literal("  \u2764 " + Ui.number(r.health()) + "/" + Ui.number(r.maxHealth()))), Theme.TEXT, 2);
        }
        y += 2;
        if (recruit) {
            Component label = Component.translatable(K + "recruit.price");
            int lw = font.width(label) + 3;
            Ui.text(host, x, y, lw, label, Theme.MUTED);
            float iconTop = IconLine.emeraldTop(y, ItemIcon.SIZE);
            int iconY = (int) Math.floor(iconTop);
            host.add(new ItemIcon(new ItemStack(Items.EMERALD), x + lw, iconY, label).shift(iconTop - iconY));
            int colour = in.affordable() ? Theme.TEXT : Theme.NEGATIVE;
            int vx = lw + ItemIcon.SIZE + 2;
            y = Math.max(Ui.text(host, x + vx, y, w - vx, Component.literal(Integer.toString(in.cost())).withStyle(net.minecraft.ChatFormatting.BOLD), colour), iconY + ItemIcon.SIZE + 2);
            if (!in.affordable()) y = Ui.text(host, x, y, w, Component.translatable(K + "recruit.not_enough"), Theme.NEGATIVE);
            y = Ui.text(host, x, y, w, Component.translatable(K + "recruit.slots", in.slotsNow(), in.slotsAfter()));
            if (in.mount().isPresent()) y = Ui.text(host, x, y, w, Component.translatable(K + "recruit.mount." + in.mount().get().name().toLowerCase(Locale.ROOT)
                    + (in.pair() ? "_pair" : "")), Theme.MUTED);
        } else {
            if (in.pair()) {
                y = Ui.text(host, x, y, w, Component.translatable(K + "release_pair", in.riders().get(0).label(), in.riders().get(1).label()), Theme.TEXT);
            }
            y = Ui.text(host, x, y + 2, w, GuardText.of(K + "release_warning", in.pair() ? GuardGender.NEUTRAL : in.gender()), Theme.NEGATIVE);
        }
        Ui.Btn ok = new Ui.Btn(Component.translatable(K + (recruit ? "recruit.confirm" : "release_confirm")), in.canConfirm(),
                in.canConfirm() ? null : Component.translatable(K + "recruit.not_enough"), b -> confirm.run())
                .variant(recruit ? SpriteButton.Variant.GREEN : SpriteButton.Variant.RED);
        if (recruit) ok = ok.icon(new ItemStack(Items.EMERALD));
        Ui.Btn okButton = ok;
        host.footer(fy -> Ui.buttons(host, x, fy + 2, w, List.of(okButton,
                new Ui.Btn(Component.translatable(K + "cancel"), b -> cancel.run()).variant(SpriteButton.Variant.GREY))));
        return y;
    }

    /** A small item that only shows and narrates its text. */
    private static final class ItemIcon extends AbstractWidget {
        static final int SIZE = 12;
        private final ItemStack stack;
        private float shift;

        ItemIcon(ItemStack stack, int x, int y, Component description) {
            super(x, y, SIZE, SIZE, description);
            this.stack = stack;
            this.active = false;
        }

        /** A fractional vertical offset, for drawing only. */
        ItemIcon shift(float dy) {
            this.shift = dy;
            return this;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(getX(), getY() + shift);
            graphics.pose().scale(SIZE / 16F, SIZE / 16F);
            graphics.item(stack, 0, 0);
            graphics.pose().popMatrix();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }
}
