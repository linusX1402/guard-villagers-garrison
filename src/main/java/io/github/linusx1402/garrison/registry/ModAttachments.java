package io.github.linusx1402.garrison.registry;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.MountLink;
import java.util.function.Supplier;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ModAttachments {
    private static final Logger LOGGER = LoggerFactory.getLogger(GarrisonMod.MOD_ID);

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, GarrisonMod.MOD_ID);

    /** Saved with the guard; no sync handler, so it never leaves the server. */
    public static final Supplier<AttachmentType<GuardDuty>> GUARD_DUTY = ATTACHMENT_TYPES.register("guard_duty",
            () -> AttachmentType.builder(() -> GuardDuty.UNASSIGNED).serialize(new DutySerializer()).build());

    /**
     * The guard's gender as the owner chose it or as its first name gave it. Empty = not saved yet (a guard from an older world):
     * the name decides once, see {@code GuardGenders}. NEUTRAL is a stored choice. Server only. {@code copyOnDeath} covers mods that use NeoForge's clone event; Guard Villagers' own
     * guard-to-zombie-villager change fires none, so a zombified, cured and re-recruited guard is a new entity whose gender comes from its name.
     */
    public static final Supplier<AttachmentType<java.util.Optional<io.github.linusx1402.garrison.naming.GuardGender>>> GUARD_GENDER =
            ATTACHMENT_TYPES.register("guard_gender", () -> AttachmentType.<java.util.Optional<io.github.linusx1402.garrison.naming.GuardGender>>builder(() -> java.util.Optional.empty())
                    .serialize(io.github.linusx1402.garrison.naming.GuardGender.CODEC
                            .xmap(java.util.Optional::of, o -> o.orElse(io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL)).fieldOf("guard_gender"),
                            java.util.Optional::isPresent)
                    .copyOnDeath().build());

    /** Which horse the guard rides. Saved only for mounted guards; never synced and not copied on death. */
    public static final Supplier<AttachmentType<MountLink>> MOUNT = ATTACHMENT_TYPES.register("mount",
            () -> AttachmentType.builder(() -> MountLink.EMPTY).serialize(new MountSerializer()).build());

    /**
     * Set on mobs that arrived by a farmable route (spawner, spawn egg, dispenser, command), and on what they
     * convert or split into. Killing or curing such a mob earns nothing. Copied on conversion by NeoForge.
     */
    public static final Supplier<AttachmentType<Boolean>> UNEARNED = ATTACHMENT_TYPES.register("unearned",
            () -> AttachmentType.builder(() -> Boolean.FALSE)
                    .serialize(com.mojang.serialization.Codec.BOOL.fieldOf("unearned"), Boolean::booleanValue)
                    .copyOnDeath().build());

    /** Working state of the duty AI. Only whether an assigned guard was on its way is saved, see {@link DutyState}. */
    public static final Supplier<AttachmentType<DutyState>> DUTY_STATE = ATTACHMENT_TYPES.register("duty_state",
            () -> AttachmentType.builder(DutyState::new).serialize(new DutyState.Serializer()).build());

    /** Game time from which the guard may be given food again by a farmer or fisherman. Missing in old saves: ready. */
    public static final Supplier<AttachmentType<Long>> FOOD_READY_AT = ATTACHMENT_TYPES.register("food_ready_at",
            () -> AttachmentType.builder(() -> 0L)
                    .serialize(com.mojang.serialization.Codec.LONG.fieldOf("food_ready_at"), t -> t != 0L).build());

    /** The guard's four extra slots. Server only, no copyOnDeath; a copy goes through the serializer (deep). */
    public static final Supplier<AttachmentType<io.github.linusx1402.garrison.store.GuardStore>> GUARD_STORE = ATTACHMENT_TYPES.register("guard_store",
            () -> AttachmentType.builder(io.github.linusx1402.garrison.store.GuardStore::new)
                    .serialize(new io.github.linusx1402.garrison.store.GuardStore.Serializer()).build());

    /** How many guards a smith repaired on which day. Saved with the villager, never synced; missing in old saves: none yet. */
    public static final Supplier<AttachmentType<io.github.linusx1402.garrison.support.SmithRepair.Day>> SMITH_DAY = ATTACHMENT_TYPES.register("smith_day",
            () -> AttachmentType.builder(() -> io.github.linusx1402.garrison.support.SmithRepair.Day.NONE)
                    .serialize(io.github.linusx1402.garrison.support.SmithRepair.Day.CODEC.fieldOf("smith_day"),
                            d -> !d.equals(io.github.linusx1402.garrison.support.SmithRepair.Day.NONE)).build());

    /** Game time from which a fletcher may give the guard tipped arrows again. Missing in old saves: ready. */
    public static final Supplier<AttachmentType<Long>> ARROWS_READY_AT = ATTACHMENT_TYPES.register("arrows_ready_at",
            () -> AttachmentType.builder(() -> 0L)
                    .serialize(com.mojang.serialization.Codec.LONG.fieldOf("arrows_ready_at"), t -> t != 0L).build());

    /** The weapon a guard put aside while it eats with the main hand; inactive otherwise. Saved, never synced, not copied on death. */
    public static final Supplier<AttachmentType<io.github.linusx1402.garrison.store.StowedWeapon>> STOWED_WEAPON = ATTACHMENT_TYPES.register("stowed_weapon",
            () -> AttachmentType.builder(() -> io.github.linusx1402.garrison.store.StowedWeapon.NONE)
                    .serialize(new io.github.linusx1402.garrison.store.StowedWeapon.Serializer()).build());

    private ModAttachments() {}

    /** Reads leniently: bad saved data must never stop a guard from loading. */
    static final class DutySerializer implements IAttachmentSerializer<GuardDuty> {
        @Override
        public GuardDuty read(IAttachmentHolder holder, ValueInput input) {
            try {
                var parsed = input.read(GuardDuty.MAP_CODEC);
                if (parsed.isPresent()) return parsed.get();
                LOGGER.warn("Malformed guard duty on {}; resetting to unassigned", holder);
            } catch (RuntimeException e) {
                LOGGER.warn("Unreadable guard duty on {}; resetting to unassigned", holder, e);
            }
            return GuardDuty.UNASSIGNED;
        }

        @Override
        public boolean write(GuardDuty duty, ValueOutput output) {
            if (duty.equals(GuardDuty.UNASSIGNED)) return false;
            output.store(GuardDuty.MAP_CODEC, duty);
            return true;
        }
    }

    /** Reads leniently like {@link DutySerializer}; foot guards write nothing. */
    static final class MountSerializer implements IAttachmentSerializer<MountLink> {
        @Override
        public MountLink read(IAttachmentHolder holder, ValueInput input) {
            try {
                var parsed = input.read(MountLink.MAP_CODEC);
                if (parsed.isPresent()) return parsed.get();
                LOGGER.warn("Malformed mount link on {}; resetting to empty", holder);
            } catch (RuntimeException e) {
                LOGGER.warn("Unreadable mount link on {}; resetting to empty", holder, e);
            }
            return MountLink.EMPTY;
        }

        @Override
        public boolean write(MountLink link, ValueOutput output) {
            if (link.equals(MountLink.EMPTY)) return false;
            output.store(MountLink.MAP_CODEC, link);
            return true;
        }
    }
}
