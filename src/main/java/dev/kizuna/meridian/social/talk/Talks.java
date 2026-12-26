package dev.kizuna.meridian.social.talk;

import dev.kizuna.meridian.currency.TradeCounter;
import dev.kizuna.meridian.humanoid.fabric.HumanoidEscape;
import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeech;
import dev.kizuna.meridian.social.SocialMod;
import dev.kizuna.meridian.social.act.SocialActs;
import dev.kizuna.meridian.social.person.Person;
import dev.kizuna.meridian.social.person.Persons;
import dev.kizuna.meridian.social.person.Voice;
import dev.kizuna.meridian.social.rules.Attitude;
import dev.kizuna.meridian.social.rules.AttitudeRules;
import dev.kizuna.meridian.social.bridge.BodyBridge;
import dev.kizuna.meridian.social.rules.ArmRules;
import dev.kizuna.meridian.social.rules.Fact;
import dev.kizuna.meridian.social.rules.GestureRules;
import dev.kizuna.meridian.social.rules.TalkRules;
import dev.kizuna.meridian.social.rules.Temper;
import dev.kizuna.playeranimation.mobs.MobIdlePoses;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Item;

/**
 * 此刻开着的搭话。一位人物同时只和一名玩家说话，一名玩家同时也只和一位说话；谈着的时候人被留在原地，
 * 谈完、走开、等久了、出了麻烦都会放开。只在服务端主线程用。
 */
public final class Talks {
    /** 手里亮着这些算亮着兵器，胆小的人会往后缩。 */
    public static final TagKey<Item> DRAWN_WEAPONS = TagKey.create(Registries.ITEM, SocialMod.id("drawn_weapons"));
    /** 他刚挨过打、还没缓过来的这么多刻里不开口。 */
    private static final int SHAKEN_TICKS = 100;
    /** 记仇的那一句隔这么多刻才再说一遍，免得连点刷屏。 */
    private static final int REBUFF_GAP = 100;
    private static final Map<UUID, Talk> BY_PLAYER = new HashMap<>();
    private static final Map<UUID, Talk> BY_MOB = new HashMap<>();
    /** 说完告辞的话、手势还没做完的人。 */
    private static final List<Parting> PARTING = new ArrayList<>();
    private static final Map<UUID, Integer> REBUFFED = new HashMap<>();
    private static volatile Standing standing = (player, mob, person) -> Attitude.PLAIN;

    /** releaseAt：最迟这一刻放人；手势做完了就提前放。 */
    private record Parting(Talk talk, int releaseAt) { }

    private Talks() { }

    public static void standing(Standing source) {
        standing = source;
    }

    /** 这名玩家正和谁谈着。 */
    public static Optional<Talk> of(ServerPlayer player) {
        return Optional.ofNullable(BY_PLAYER.get(player.getUUID()));
    }

    /** 这个人正被谁搭着话。 */
    public static Optional<Talk> of(Mob mob) {
        return Optional.ofNullable(BY_MOB.get(mob.getUUID()));
    }

    /**
     * 玩家对这个人伸手。有铜钱货单的直接开交易窗，没东西可卖的开搭话窗。
     *
     * @return 这一下归这里管了（开了窗，或他不理、顾不上）；不是可以搭话的人、或者只有原版交易的人返回 false，
     *         交给别的处理（原版的右键会开原版的交易界面）
     */
    public static boolean approach(ServerPlayer player, Mob mob) {
        Optional<Person> known = Persons.of(mob);
        if (known.isEmpty() || !mob.isAlive()) {
            return false;
        }
        Talk open = BY_MOB.get(mob.getUUID());
        if (open != null) {
            // 正和这名玩家谈着：窗被挤到后面了就再发一遍；正和别人谈着：不理。
            if (open.player() == player) {
                open.touch();
                sync(open);
            }
            return true;
        }
        if (unavailable(mob) || shaken(player)) {
            return true;
        }
        Person person = known.get();
        int now = player.level().getServer().getTickCount();
        if (Grudges.holds(mob, player)) {
            Integer last = REBUFFED.get(mob.getUUID());
            if (last == null || now - last >= REBUFF_GAP) {
                REBUFFED.put(mob.getUUID(), now);
                Component line = person.voice().line(mob, player, Fact.GRUDGE, Attitude.REFUSE,
                        mob.getRandom().nextInt(Fact.GRUDGE.variants));
                if (!line.equals(Voice.SILENT)) {
                    HumanoidSpeech.SPOKE.invoker().spoke(mob, player, line);
                }
                // 扭头不理：他没被留住，可能正走着，这一段只动上身。
                ArmRules.Arms arms = BodyBridge.arms(mob);
                mob.addTag(MobIdlePoses.GESTURE_PREFIX
                        + GestureRules.handed(GestureRules.REBUFF, arms.left(), arms.right()));
            }
            return true;
        }
        // 转头去找别人：前一位照样说句告辞的话，玩家这头不另抱拳。
        of(player).ifPresent(other -> other.end(TalkRules.End.APART));
        boolean armed = player.getMainHandItem().is(DRAWN_WEAPONS);
        Attitude attitude = AttitudeRules.settle(standing.regard(player, mob, person), person.temper(), armed);
        boolean stall = SocialActs.sells(person, attitude);
        if (!stall && SocialActs.barters(person, attitude, mob)) {
            return false;
        }
        Holds.hold(mob, player);
        Talk talk = new Talk(player, mob, person, attitude, now);
        BY_PLAYER.put(player.getUUID(), talk);
        BY_MOB.put(mob.getUUID(), talk);
        boolean flinch = armed && person.temper() == Temper.TIMID;
        String gesture = GestureRules.greet(attitude, flinch, talk.pick());
        talk.shop(stall);
        if (!stall || !SocialActs.shop(talk, gesture)) {
            talk.shop(false);
            talk.say(talk.line(flinch ? Fact.ARMED : Fact.GREET), gesture);
        }
        Salutes.hail(player);
        return true;
    }

    /** 他此刻顾不上说话：睡着、有对手、在逃、刚挨过打、被捆着、谈完正要走、正做着买卖。 */
    static boolean unavailable(Mob mob) {
        if (mob.isSleeping() || mob.getTarget() != null || mob.entityTags().contains(Holds.TAG)
                || mob.entityTags().contains(HumanoidEscape.RESTRAINED_TAG)) {
            return true;
        }
        // 正和别的客人做着原版交易。
        if (mob instanceof AbstractVillager merchant && merchant.isTrading()) {
            return true;
        }
        if (mob.getBrain().isActive(Activity.PANIC) || mob.getBrain().isActive(Activity.FIGHT)) {
            return true;
        }
        return shaken(mob);
    }

    /** 刚挨过打，还没缓过来；玩家这样时也不是说话的时候。 */
    private static boolean shaken(LivingEntity entity) {
        return entity.getLastHurtByMob() != null
                && entity.tickCount - entity.getLastHurtByMobTimestamp() < SHAKEN_TICKS;
    }

    /** 玩家点了窗里的一件事。过期的、不在列的点了不算。 */
    public static void pick(ServerPlayer player, UUID session, Identifier act) {
        Talk talk = BY_PLAYER.get(player.getUUID());
        if (talk == null || !talk.id().equals(session) || !SocialActs.offered(talk).contains(act)) {
            return;
        }
        talk.touch();
        SocialActs.get(act).ifPresent(chosen -> chosen.perform(talk));
        if (!talk.over()) {
            sync(talk);
        }
    }

    /** 玩家自己关了窗。 */
    public static void closed(ServerPlayer player, UUID session) {
        Talk talk = BY_PLAYER.get(player.getUUID());
        if (talk != null && talk.id().equals(session)) {
            talk.end(TalkRules.End.LEFT);
        }
    }

    static void sync(Talk talk) {
        ServerPlayer player = talk.player();
        if (!talk.shopping() && !player.hasDisconnected() && ServerPlayNetworking.canSend(player, TalkWire.State.TYPE)) {
            ServerPlayNetworking.send(player, new TalkWire.State(talk.id(), talk.mob().getId(),
                    talk.mob().getDisplayName(), talk.attitude().key, talk.lines(), SocialActs.offered(talk)));
        }
    }

    static void aside(Talk talk) {
        ServerPlayer player = talk.player();
        if (!player.hasDisconnected() && ServerPlayNetworking.canSend(player, TalkWire.Aside.TYPE)) {
            ServerPlayNetworking.send(player, new TalkWire.Aside(talk.id()));
        }
    }

    static void ended(Talk talk, TalkRules.End reason) {
        BY_PLAYER.remove(talk.player().getUUID(), talk);
        BY_MOB.remove(talk.mob().getUUID(), talk);
        ServerPlayer player = talk.player();
        if (!player.hasDisconnected() && ServerPlayNetworking.canSend(player, TalkWire.Close.TYPE)) {
            ServerPlayNetworking.send(player, new TalkWire.Close(talk.id()));
        }
        Mob mob = talk.mob();
        if (reason == TalkRules.End.LEFT) {
            // 玩家自己说的告辞（点了告辞、关了窗）：抱一抱拳。走开、等久了散的不抱。
            Salutes.part(player);
        }
        if (reason.parting() && mob.isAlive()) {
            talk.say(talk.line(Fact.FAREWELL), GestureRules.farewell(talk.attitude(), talk.pick()));
            PARTING.add(new Parting(talk, mob.level().getServer().getTickCount() + TalkRules.PARTING_TICKS));
        } else {
            Holds.release(mob);
        }
    }

    public static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        for (Talk talk : List.copyOf(BY_PLAYER.values())) {
            ServerPlayer player = talk.player();
            Mob mob = talk.mob();
            boolean present = player.isAlive() && !player.hasDisconnected() && mob.isAlive()
                    && player.level() == mob.level();
            double distance = present ? player.distanceTo(mob) : 0;
            TalkRules.ending(present, false /* trouble */, distance, talk.idle()).ifPresent(talk::end);
            // 直奔买卖来的，交易窗一关就算告辞。
            if (!talk.over() && talk.shopping() && !TradeCounter.trading(player, mob)) {
                talk.end(TalkRules.End.LEFT);
            }
            if (!talk.over()) {
                talk.gesture();
            }
        }
        PARTING.removeIf(parting -> {
            Mob mob = parting.talk().mob();
            if (mob.isAlive() && now < parting.releaseAt()) {
                parting.talk().gesture();
                // 他原来摆着别的姿态的，要先收回垂手站才起手势，比打标签那一刻晚：动画那头说还在做就再等。
                if (!parting.talk().settled() || MobIdlePoses.gesturing(mob)) {
                    return false;
                }
            }
            Holds.release(mob);
            return true;
        });
        REBUFFED.values().removeIf(at -> now - at >= REBUFF_GAP);
        Notices.tick(server);
    }

    /** 有人挨了打：谈着的立刻散，正告辞的立刻放开，好让他逃、让他还手；打人的是玩家就记一笔。 */
    public static void struck(LivingEntity victim, Entity attacker) {
        if (victim instanceof ServerPlayer player) {
            of(player).ifPresent(talk -> talk.end(TalkRules.End.TROUBLE));
            return;
        }
        if (!(victim instanceof Mob mob)) {
            return;
        }
        of(mob).ifPresent(talk -> talk.end(TalkRules.End.TROUBLE));
        PARTING.removeIf(parting -> {
            if (parting.talk().mob() == mob) {
                Holds.release(mob);
                return true;
            }
            return false;
        });
        if (attacker instanceof ServerPlayer striker && Persons.of(mob).isPresent()) {
            Grudges.remember(mob, striker);
        }
    }

    /** 载入一个带着留人记号、却没有对应搭话的人（上回停服或崩溃时正谈着）：放开。 */
    public static void loaded(Entity entity) {
        if (entity instanceof Mob mob && mob.entityTags().contains(Holds.TAG) && !BY_MOB.containsKey(mob.getUUID())
                && PARTING.stream().noneMatch(parting -> parting.talk().mob() == mob)) {
            Holds.release(mob);
        }
    }

    /** 停服：全部散场、放人，不让谁带着关掉的 AI 存盘。 */
    public static void clear() {
        for (Talk talk : List.copyOf(BY_PLAYER.values())) {
            talk.end(TalkRules.End.GONE);
        }
        PARTING.forEach(parting -> Holds.release(parting.talk().mob()));
        PARTING.clear();
        REBUFFED.clear();
        Notices.clear();
        BY_PLAYER.clear();
        BY_MOB.clear();
    }
}
