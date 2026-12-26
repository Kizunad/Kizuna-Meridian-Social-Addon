package dev.kizuna.meridian.social.client;

import static org.apache.commons.lang3.Validate.isTrue;

import com.mojang.authlib.GameProfile;
import dev.kizuna.inventoryui.client.ClientModule;
import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.inventoryui.workspace.UiVersion;
import dev.kizuna.inventoryui.window.UiWindowManager;
import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeech;
import dev.kizuna.meridian.social.Social;
import dev.kizuna.meridian.currency.client.CounterButtons;
import dev.kizuna.meridian.social.SocialMod;
import dev.kizuna.meridian.social.act.SocialActs;
import dev.kizuna.meridian.social.place.Place;
import dev.kizuna.meridian.social.talk.TalkWire;
import dev.kizuna.meridian.social.talk.Talks;
import dev.kizuna.meridian.taunts.fabric.BubblePayload;
import dev.kizuna.meridian.technique.fabric.testing.RecordingConnection;
import dev.kizuna.meridian.technique.fabric.testing.TestPlayers;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * 搭话的真客户端录像：走到村民跟前盯着他、右键、他转身招呼、问一回路、点告辞、他接着走。拍两遍：
 * 第一遍是玩家自己的眼睛，鼠标真点，看得到准星旁的图标和搭话窗；第二遍从侧面看两个人的身子。
 * 机位换到别的实体上时原版不画本机玩家，所以侧面那一遍另登录一个替身玩家去搭话、告辞，
 * 拍到的就是旁边另一个玩家眼里的样子；本机玩家退到机位后面。
 * 第三遍还是自己的眼睛，对面换成农夫：搭话窗里多出「交易」「换货」，点「交易」，搭话窗收起、铜钱交易窗开出来；
 * 点交易窗右上角的关窗钮，搭话窗回来，再告辞。
 * 第四遍也从侧面：替身手里亮着剑去搭话，胆小的村民往后一缩；告辞后打他一下，等他缓过来再搭话，他扭头不理。
 * 帧存到 ../talk-frames/&lt;段&gt;/，frames.tsv 记世界刻和这一刻在做什么；第三遍另存 windows.txt 记交易窗摆在哪。
 */
public final class TalkRecording implements FabricClientGameTest {
    private static final Path FRAMES = Path.of("../talk-frames");
    private static final int FOV = 60;
    private static final int SCALE = 2;
    /** 只说了一句话时搭话窗的外框不该高过这个数（标题栏、称呼、一句话、一排按钮）。 */
    private static final int TALLEST = 84;
    /** 货币仓交易窗的窗口类型。 */
    private static final String COUNTER = "meridian_currency:counter";
    /** 交易窗定义里的最小高；比这还矮就是被别的窗挤扁了。 */
    private static final int COUNTER_LOWEST = 206;
    /** 界面底座展开窗的关窗钮：标题栏右端往里 5 起宽 8，标题栏高 14；这里取它的正中。 */
    private static final int CLOSE_FROM_RIGHT = 9;
    private static final int CLOSE_FROM_TOP = 7;
    private static final int SECOND = 20;
    private static final int SETTLE = 40;
    private static final int LIMIT = 400;
    /** 每段换一块地。 */
    private static final int APART = 96;
    private static final double EYE = 1.62;
    /** 开拍前玩家朝的方向：偏开村民六十度。先盯上了，他点头和出图标就都落在开拍之前，拍不到。 */
    private static final float ASIDE = -150F;
    private static final String TURNING = "转过来看他";
    /** 转过来时每帧转这么多度。 */
    private static final float TURN = 6F;
    /**
     * 侧面那一遍本机玩家退到机位后面这么远，背过身去，免得村民去看他。不能再远：头顶气泡只发给说话的人
     * 16 格内的玩家，退到外头这台客户端就收不到气泡了。
     */
    private static final int BACKSTAGE = 10;
    private static final String STAND_IN = "talk_stand_in";
    private static final String TEAM = "talk_film";
    /** Human 每 tick 检查必装的界面通道，缺了就暂停身体；动画库缺了通道会把人断开。搭话的三条也要在，不然不发包。 */
    private static final List<Identifier> CHANNELS = List.of(Identifier.parse("meridian:body_view"),
            Identifier.parse("meridian:gathering_response"), Identifier.parse("meridian:opening_response"),
            Identifier.parse("meridian_progression:event"), Identifier.parse("kizuna_players_animation:play"),
            Identifier.parse("kizuna_players_animation:stop"), TalkWire.State.TYPE.id(), TalkWire.Close.TYPE.id(),
            TalkWire.Hint.TYPE.id());
    /** 村民原本的移动速度。 */
    private static final double WALK = 0.5;
    /** 告辞后给村民的去处：顺着原来的方向再往东这么远。 */
    private static final double ONWARD = 9;
    /** 原版村民闲逛时的步速倍数。 */
    private static final float STROLL = 0.5F;
    /** 只拍名字里带这几段之一的，逗号隔开；空着全拍。 */
    private static final List<String> ONLY = List.of(System.getProperty("meridian.social.take", "").split(","));
    private static final List<String> FAULTS = new ArrayList<>();
    private static final String ONWARDS = "他接着走";
    /** 录像里问路指的那一处：名字是占位，方位在他西北这么远（两个方向各这么多格）。 */
    private static final String FORD = "柳河渡";
    private static final int WAY = 80;
    /** 挨了打以后等这么多刻再搭话：他得先慌完、缓过来（缓过来要 100 刻）。 */
    private static final int CALMED = 160;
    /** 右键够得着人的距离（格），比真客户端的 3 格略松，留出站位的零头。 */
    private static final double REACH = 3.5;
    /**
     * 气泡在客户端按真实时间留 4 秒，游戏里就是 80 刻。录像一帧一刻、每帧要零点几秒真实时间，不管的话气泡只闪四五帧。
     * 所以把说过的话记下来，头这么多刻里每帧给本机再发一遍同一个气泡，最后一遍发完它自己再留四五帧，合起来约 80 刻。
     */
    private static final int BUBBLE_TICKS = 75;
    private static final List<Spoken> SPOKEN = new ArrayList<>();

    /** 谁在哪一刻说了什么。 */
    private record Spoken(int speaker, Component line, long tick) { }

    private ClientGameTestContext context;
    private TestServerContext host;
    private TalkModule module;

    @Override
    public void runTest(ClientGameTestContext context) {
        this.context = context;
        try (var world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            host = world.getServer();
            module = FabricLoader.getInstance().getEntrypoints("kizuna_inventory_ui", ClientModule.class).stream()
                    .filter(TalkModule.class::isInstance).map(TalkModule.class::cast).findFirst().orElseThrow();
            prepare();
            film("villager-first", 1, true /* own eyes */, Plot.PLAIN);
            // 和第一段同一块地：第一段的村民收场时已经清掉。再往东一档会跨进 Roads 的下一个区域，
            // 12-20 那一遍在那里开拍时村民没到客户端。
            film("farmer-trade", 1, true /* own eyes */, Plot.TRADE);
            context.runOnClient(client -> {
                // 侧面只看人，热键栏和准星收起来。
                if (!client.gui.hud.isHidden()) {
                    client.gui.hud.toggle();
                }
            });
            // 替身头顶不挂名字。
            host.runCommand("team add " + TEAM);
            host.runCommand("team modify " + TEAM + " nametagVisibility never");
            context.waitTicks(SETTLE);
            film("villager-side", 2, false /* own eyes */, Plot.PLAIN);
            // 和上一段同一块地，上一段的村民和替身收场时已经清掉。
            film("armed-side", 2, false /* own eyes */, Plot.ARMED);
            isTrue(FAULTS.isEmpty(), "录像有毛病：%s", String.join("；", FAULTS));
            Files.writeString(Path.of("../social-client-results.txt"), "success=true\n");
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private void prepare() {
        HumanoidSpeech.SPOKE.register((speaker, addressee, line) ->
                SPOKEN.add(new Spoken(speaker.getId(), line, speaker.level().getGameTime())));
        // 新世界里没有叫得出名字的地方，问路没得指：给录像添一处，在他的西北边（他面朝西，就是右前方，朝着侧面的机位）。
        Social.places((level, near) -> List.of(new Place("talk_film_ford", Component.literal(FORD), near.offset(-WAY, 0, -WAY))));
        host.runOnServer(server -> {
            server.setDifficulty(Difficulty.NORMAL, true /* forced */);
            var level = server.overworld();
            level.getGameRules().set(GameRules.SPAWN_MONSTERS, false /* value */, server);
            var enemies = new ArrayList<Entity>();
            level.getAllEntities().forEach(entity -> {
                if (entity instanceof Enemy) {
                    enemies.add(entity);
                }
            });
            enemies.forEach(Entity::discard);
        });
        for (String command : List.of("time set noon", "weather clear", "gamerule advance_time false",
                "gamemode survival @a")) {
            host.runCommand(command);
        }
        context.runOnClient(client -> {
            client.options.fov().set(FOV);
            client.options.guiScale().set(SCALE);
            client.resizeGui();
            client.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            var runtime = InventoryUiClient.runtime();
            runtime.motion(false /* enabled */);
            runtime.uiVersion(UiVersion.MODERN);
        });
        context.waitTicks(SETTLE);
    }

    /** 一段戏演什么。 */
    private enum Plot {
        /** 招呼、问一回路、告辞。 */
        PLAIN,
        /** 对面是农夫：右键直接开交易窗，点「搭话」转去搭话窗，再从那里点一回「交易」。 */
        TRADE,
        /** 手里亮着剑去搭话；告辞后打他一下，再搭话他不理。 */
        ARMED
    }

    private void film(String name, int slot, boolean ownEyes, Plot plot) {
        if (ONLY.stream().noneMatch(name::contains)) {
            return;
        }
        try {
            new Take(name, slot, ownEyes, plot).film();
        } catch (IllegalStateException failure) {
            FAULTS.add(failure.getMessage());
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private final class Take {
        private final String name;
        private final int slot;
        private final boolean ownEyes;
        private final Plot plot;
        /** 对面是农夫，中间多点一回「交易」。 */
        private final boolean trade;
        private final List<String> rows = new ArrayList<>();
        private Path directory;
        private int villager = -1;
        private int camera = -1;
        /** 侧面那一遍替玩家搭话的替身；自己眼睛那一遍没有。 */
        private UUID standIn;
        private RecordingConnection link;
        /** 搭话的人站的地方。 */
        private Vec3 spot = Vec3.ZERO;
        /** 村民开拍时站的地方：侧面的机位照它定，他走开以后机位不跟。 */
        private Vec3 mark = Vec3.ZERO;
        /** 告辞后给村民的去处；没到那一步是 null。 */
        private Vec3 onward;
        private String beat = "";

        private Take(String name, int slot, boolean ownEyes, Plot plot) {
            this.name = name;
            this.slot = slot;
            this.ownEyes = ownEyes;
            this.plot = plot;
            this.trade = plot == Plot.TRADE;
        }

        /** 这一遍搭话的人：自己眼睛那一遍是本机玩家，侧面那一遍是替身。 */
        private ServerPlayer talker(MinecraftServer server) {
            return standIn == null ? player(server) : server.getPlayerList().getPlayer(standIn);
        }

        void film() throws IOException {
            directory = Files.createDirectories(FRAMES.resolve(name));
            try (var stale = Files.list(directory)) {
                for (Path old : stale.toList()) {
                    Files.delete(old);
                }
            }
            try {
                place();
                // 进世界时别的模组往聊天栏里写的提示和这段戏无关，开拍前清掉；之后他说的话照常进聊天栏。
                context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false /* clearSentMsgHistory */));
                beat = TURNING;
                idle(SECOND / 2);
                beat = "盯着他";
                idle(2 * SECOND + SECOND / 2);
                if (ownEyes && !context.computeOnClient(SocialClient::showing)) {
                    FAULTS.add(name + "：盯了两秒准星旁没出图标");
                }
                beat = "右键搭话";
                reach();
                until("没搭上话", server -> Talks.of(talker(server)).isPresent());
                if (trade) {
                    browse();
                }
                if (ownEyes) {
                    untilClient("窗没开", client -> module.view != null);
                    // 窗要落在画面下三分之一，不挡他的脸和手上的动作；话只有一句时窗不该留大片空底。
                    int[] box = context.computeOnClient(client -> {
                        var bounds = module.bounds();
                        return new int[] {bounds.y(), bounds.height(), client.getWindow().getGuiScaledHeight()};
                    });
                    if (box[0] * 3 < box[2] * 2) {
                        FAULTS.add(name + "：搭话窗上沿 " + box[0] + " 高出画面下三分之一（屏高 " + box[2] + "）");
                    }
                    if (!trade && box[1] > TALLEST) {
                        FAULTS.add(name + "：只说了一句，搭话窗却有 " + box[1] + " 高");
                    }
                }
                beat = plot == Plot.ARMED ? "他见了剑一缩" : "他招呼";
                idle(3 * SECOND);
                if (plot == Plot.PLAIN) {
                    beat = "问路";
                    click(SocialActs.ASK_WAY);
                    beat = "他指路";
                    idle(3 * SECOND);
                }
                if (trade) {
                    beat = "点交易";
                    click(SocialActs.TRADE);
                    untilClient("交易窗没开", client -> counter() != null);
                    beat = "交易窗开着";
                    idle(SECOND);
                    note();
                    idle(3 * SECOND);
                    if (host.computeOnServer(server -> Talks.of(talker(server)).isEmpty())) {
                        FAULTS.add(name + "：开了交易窗，搭话却散了");
                    }
                    beat = "关交易窗";
                    shut();
                    untilClient("交易窗关了搭话窗没回来", client -> module.view != null && module.bounds() != null);
                    beat = "搭话窗回来";
                    idle(2 * SECOND);
                }
                beat = "告辞";
                if (plot != Plot.ARMED) {
                    host.runOnServer(server -> ((Mob) server.overworld().getEntity(villager))
                            .getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(WALK));
                }
                click(SocialActs.LEAVE);
                until("告辞了没散", server -> Talks.of(talker(server)).isEmpty());
                beat = "他告辞";
                until("告辞完没放开他", server -> !((Mob) server.overworld().getEntity(villager)).isNoAi());
                if (plot == Plot.ARMED) {
                    grudge();
                    return;
                }
                beat = ONWARDS;
                // 放开以后走不走、往哪走由原版村民自己定，有时就站着；录像里给他一个去处，看得出他确实能走了。
                // 去处每帧在 frame() 里补：搭话前那趟寻路收尾时会把行走目标抹掉，只设一次留不住。
                onward = host.computeOnServer(server -> server.overworld().getEntity(villager).position().add(ONWARD, 0, 0));
                idle(5 * SECOND);
                if (host.computeOnServer(server -> ((Mob) server.overworld().getEntity(villager)).isNoAi())) {
                    FAULTS.add(name + "：谈完五秒他还站着不动");
                }
                if (trade && counter() != null) {
                    FAULTS.add(name + "：告辞五秒了交易窗还开着");
                }
            } finally {
                Files.writeString(directory.resolve("frames.tsv"), "frame\tworld_tick\tbeat\n" + String.join("\n", rows) + "\n");
                host.runOnServer(server -> {
                    Talks.of(talker(server)).ifPresent(talk -> talk.end(dev.kizuna.meridian.social.rules.TalkRules.End.GONE));
                    for (int id : new int[] {villager, camera}) {
                        var entity = server.overworld().getEntity(id);
                        if (entity != null) {
                            entity.discard();
                        }
                    }
                    if (link != null) {
                        link.disconnectFromClient();
                    }
                });
                context.runOnClient(client -> {
                    client.gui.setScreen(null);
                    client.setCameraEntity(client.player);
                });
            }
        }

        /** 右键农夫：一次就到交易窗，搭话窗不出来；再点窗上的「搭话」转过去。 */
        private void browse() throws IOException {
            beat = "右键直接到交易窗";
            untilClient("右键没直接开交易窗", client -> counter() != null);
            idle(SECOND);
            note();
            idle(2 * SECOND);
            context.takeScreenshot(name + "-direct");
            beat = "点搭话";
            double[] spot = context.computeOnClient(client -> CounterButtons.centre(SocialMod.id("talk")));
            context.getInput().setCursorPos(spot[0] * SCALE, spot[1] * SCALE);
            idle(SECOND / 2);
            context.runOnClient(client -> {
                var event = new MouseButtonEvent(spot[0], spot[1], new MouseButtonInfo(GLFW.GLFW_MOUSE_BUTTON_LEFT, 0));
                var screen = client.gui.screen();
                screen.mouseClicked(event, false /* doubleClick */);
                screen.mouseReleased(event);
            });
            untilClient("点了搭话交易窗没关", client -> counter() == null);
        }

        /** 打他一下，等他缓过来再搭话：他不开口谈，回一句、扭头不理。他这一段一直迈不开步，逃不出镜头。 */
        private void grudge() {
            beat = "打他一下";
            idle(SECOND / 2);
            host.runOnServer(server -> {
                var mob = (Mob) server.overworld().getEntity(villager);
                talker(server).swing(InteractionHand.MAIN_HAND, true /* updateSelf */);
                mob.hurtServer(server.overworld(), server.overworld().damageSources().playerAttack(talker(server)), 1F);
            });
            beat = "等他缓过来";
            idle(CALMED);
            follow();
            int spoken = SPOKEN.size();
            beat = "再搭话，他不理";
            double apart = host.computeOnServer(server -> (double) talker(server).distanceTo(server.overworld().getEntity(villager)));
            if (apart > REACH) {
                FAULTS.add(name + "：再搭话时他离搭话的人 " + String.format(Locale.ROOT, "%.1f", apart) + " 格，够不着（镜头里也看不到他）");
            }
            reach();
            idle(3 * SECOND);
            if (host.computeOnServer(server -> Talks.of(talker(server)).isPresent())) {
                FAULTS.add(name + "：打过他还肯谈");
            }
            if (SPOKEN.size() == spoken) {
                FAULTS.add(name + "：打过他再搭话，他没回那一句（可能还在慌，没轮到不理）");
            }
        }

        /**
         * 挨了打的村民会自己躲开（生人仓的撤退，不看移动速度），等他缓过来人已经不在镜头里。
         * 真玩家会追上去再搭话：这里把替身、机位、躲在机位后面的本机玩家一起挪到他跟前，画面上是一次切镜头。
         * 他没走远就原地不动。
         */
        private void follow() {
            if (standIn == null) {
                return;
            }
            boolean moved = host.computeOnServer(server -> {
                var level = server.overworld();
                var mob = level.getEntity(villager);
                var stand = talker(server);
                if (mob.distanceTo(stand) <= REACH && mob.position().distanceTo(mark) <= 1.5) {
                    return false;
                }
                var feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        net.minecraft.core.BlockPos.containing(mob.getX() - 2.5, 0, mob.getZ()));
                spot = new Vec3(mob.getX() - 2.5, feet.getY(), mob.getZ());
                mark = mob.position();
                stand.snapTo(spot.x, spot.y, spot.z, -90F, 0F);
                stand.setYHeadRot(-90F);
                stand.setDeltaMovement(Vec3.ZERO);
                var lens = level.getEntity(camera);
                lens.snapTo(spot.x + 1.25, spot.y + EYE, spot.z - 4.6, lens.getYRot(), lens.getXRot());
                var behind = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        net.minecraft.core.BlockPos.containing(spot.x, 0, spot.z - BACKSTAGE));
                player(server).teleportTo(level, spot.x, behind.getY(), spot.z - BACKSTAGE, java.util.Set.of(), 180F, 0F,
                        false /* resetCamera */);
                return true;
            });
            if (!moved) {
                return;
            }
            beat = "追上去";
            // 挪远了的话机位和他在客户端会先撤掉再重新出现：等两样都到了，再把镜头接回机位上。
            for (int tick = 0; tick < LIMIT; tick++) {
                context.waitTick();
                if (context.computeOnClient(client -> client.level.getEntity(villager) != null
                        && client.level.getEntity(camera) != null)) {
                    break;
                }
            }
            arrive();
            context.runOnClient(client -> client.setCameraEntity(client.level.getEntity(camera)));
            warm();
            idle(SECOND);
        }

        /** 搭话的人站定、脸先偏开，村民放在他东边两格半；侧面的机位立在两人连线的北边。 */
        private void place() {
            villager = host.computeOnServer(server -> {
                var level = server.overworld();
                int x = APART * slot;
                // 只拍后面某一段时玩家还在出生点，这块地没人加载过：没加载的区块量出来的地面高度是世界底，
                // 人会被放进基岩里掉出世界（12-23 单拍「亮剑」就是这样）。先把周围九个区块留住、读进来再量。
                for (int cx = (x >> 4) - 1; cx <= (x >> 4) + 1; cx++) {
                    for (int cz = -1; cz <= 1; cz++) {
                        level.setChunkForced(cx, cz, true /* forced */);
                        level.getChunk(cx, cz);
                    }
                }
                var ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        new net.minecraft.core.BlockPos(x, 0, 0));
                spot = new Vec3(x + 0.5, ground.getY(), 0.5);
                if (ownEyes) {
                    player(server).teleportTo(level, spot.x, spot.y, spot.z, java.util.Set.of(), ASIDE, 0F,
                            false /* resetCamera */);
                } else {
                    var behind = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            new net.minecraft.core.BlockPos(x, 0, -BACKSTAGE));
                    player(server).teleportTo(level, x + 0.5, behind.getY(), 0.5 - BACKSTAGE, java.util.Set.of(), 180F, 0F,
                            false /* resetCamera */);
                    var profile = new GameProfile(UUID.nameUUIDFromBytes(STAND_IN.getBytes(StandardCharsets.UTF_8)), STAND_IN);
                    var stand = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
                    link = new RecordingConnection(CHANNELS);
                    TestPlayers.logIn(stand, link);
                    stand.setGameMode(GameType.SURVIVAL);
                    stand.snapTo(spot.x, spot.y, spot.z, ASIDE, 0F);
                    stand.setYHeadRot(ASIDE);
                    if (plot == Plot.ARMED) {
                        stand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
                    }
                    standIn = stand.getUUID();
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                            "team join " + TEAM + " " + STAND_IN);
                }
                var mob = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
                if (trade) {
                    mob.setVillagerData(mob.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.FARMER));
                    // 没有工作方块、又没做过买卖的村民过一会儿会丢掉职业；记一点买卖经验就留得住。
                    mob.setVillagerXp(1);
                    mob.getOffers();
                }
                // 背对玩家站着，搭上话才转过来。
                mob.snapTo(x + 3.0, ground.getY(), 0.5, -90F, 0F);
                mob.setYHeadRot(-90F);
                mob.setYBodyRot(-90F);
                mob.setPersistenceRequired();
                // 搭话前别走出镜头：先让他迈不开步（头和身子照样转），告辞时还给他。
                mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
                level.addFreshEntity(mob);
                mark = mob.position();
                return mob.getId();
            });
            context.waitTicks(SETTLE);
            arrive();
            if (ownEyes) {
                return;
            }
            String tag = "talk_camera_" + slot;
            // 盔甲架的标记位只能靠 NBT 设。
            host.runOnServer(server -> server.getCommands().performPrefixedCommand(
                    server.createCommandSourceStack().withSuppressedOutput(),
                    String.format(Locale.ROOT, "summon armor_stand %.2f %.2f %.2f {Marker:1b,Invisible:1b,NoGravity:1b,"
                            + "Silent:1b,Tags:[\"%s\"]}", spot.x + 1.25, spot.y + EYE, spot.z - 4.6, tag)));
            camera = host.computeOnServer(server -> {
                for (var entity : server.overworld().getAllEntities()) {
                    if (entity.entityTags().contains(tag)) {
                        return entity.getId();
                    }
                }
                throw new IllegalStateException(name + "：机位没立起来");
            });
            context.waitTicks(2);
            context.runOnClient(client -> client.setCameraEntity(client.level.getEntity(camera)));
            warm();
        }

        /** 开拍前等村民到客户端；等不到就把服务端那头他还在不在、在哪写进失败原因，不让后面拿到空实体。 */
        private void arrive() {
            for (int tick = 0; tick < LIMIT; tick++) {
                if (context.computeOnClient(client -> client.level.getEntity(villager) != null)) {
                    return;
                }
                context.waitTick();
            }
            String there = host.computeOnServer(server -> {
                var mob = server.overworld().getEntity(villager);
                var self = player(server);
                return (mob == null ? "服务端也没有他" : "服务端有他，在 " + mob.position() + "，removed=" + mob.getRemovalReason())
                        + "；玩家在 " + self.position();
            });
            throw new IllegalStateException(name + "：村民没到客户端（" + there + "）");
        }

        /** 开拍前让机位转到位、那一带的地形画出来，替身也先过几十 tick（他不在服务端的连接列表里，没人替他调）。 */
        private void warm() {
            for (int tick = 0; tick < SETTLE; tick++) {
                context.waitTick();
                host.runOnServer(server -> {
                    var stand = talker(server);
                    if (stand != null) {
                        stand.doTick();
                    }
                });
                context.runOnClient(this::aim);
            }
        }

        /** 右键：自己眼睛那一遍走客户端的真右键；侧面那一遍替身没有客户端，由服务端替他搭话。 */
        private void reach() {
            if (ownEyes) {
                context.runOnClient(client -> {
                    var target = client.level.getEntity(villager);
                    var result = client.gameMode.interact(client.player, target, new EntityHitResult(target),
                            InteractionHand.MAIN_HAND);
                    if (result.consumesAction()) {
                        client.player.swing(InteractionHand.MAIN_HAND);
                    }
                });
            } else {
                // 和真客户端一个次序：右键的包先到，搭上话（抬手招呼登记上了），挥手的包后到。
                host.runOnServer(server -> {
                    var mob = (Mob) server.overworld().getEntity(villager);
                    Talks.approach(talker(server), mob);
                    talker(server).swing(InteractionHand.MAIN_HAND, true /* updateSelf */);
                });
            }
            frame();
        }

        /** 点搭话窗里的一个按钮：自己眼睛那一遍把鼠标挪到按钮上停半秒再点；侧面那一遍由服务端替替身点。 */
        private void click(Identifier act) {
            if (ownEyes) {
                double[] spot = context.computeOnClient(client -> {
                    var area = module.view.target(act).rect();
                    return new double[] {area.x() + area.width() / 2.0, area.y() + area.height() / 2.0};
                });
                context.getInput().setCursorPos(spot[0] * SCALE, spot[1] * SCALE);
                idle(SECOND / 2);
                // 别的窗盖在按钮上时点不到它：记一条毛病，这一下改由服务端替他点，后面的戏照拍。
                boolean covered = context.computeOnClient(client -> {
                    var top = InventoryUiClient.runtime().workspace().windows().hitTest(spot[0], spot[1]);
                    return top == null || top.key().windowType().equals(COUNTER);
                });
                if (covered) {
                    FAULTS.add(name + "：搭话窗的「" + act.getPath() + "」钮被别的窗盖住，点不到");
                    host.runOnServer(server -> Talks.of(talker(server)).ifPresent(talk ->
                            Talks.pick(talker(server), talk.id(), act)));
                } else {
                    context.runOnClient(client -> {
                        var event = new MouseButtonEvent(spot[0], spot[1], new MouseButtonInfo(GLFW.GLFW_MOUSE_BUTTON_LEFT, 0));
                        client.gui.screen().mouseClicked(event, false /* doubleClick */);
                        client.gui.screen().mouseReleased(event);
                    });
                }
            } else {
                host.runOnServer(server -> Talks.of(talker(server)).ifPresent(talk ->
                        Talks.pick(talker(server), talk.id(), act)));
            }
            frame();
        }

        /** 交易窗这会儿的外框；没开是 null。 */
        private UiWindowManager.Rect counter() {
            return context.computeOnClient(client -> InventoryUiClient.runtime().workspace().windows().snapshot().stream()
                    .filter(state -> state.key().windowType().equals(COUNTER) && !state.closed())
                    .map(UiWindowManager.WindowState::bounds).findFirst().orElse(null));
        }

        /** 交易窗摆在哪记下来，看片的人对得上；搭话窗这时该是收起的，交易窗该是完整的一个窗。 */
        private void note() throws IOException {
            var shop = counter();
            var talk = context.computeOnClient(client -> module.bounds());
            int[] screen = context.computeOnClient(client -> new int[] {client.getWindow().getGuiScaledWidth(),
                    client.getWindow().getGuiScaledHeight()});
            Files.writeString(directory.resolve("windows.txt"), "screen " + screen[0] + "x" + screen[1] + "\ntrade " + shop
                    + "\ntalk " + (talk == null ? "收起" : talk.toString()) + "\n");
            if (talk != null) {
                FAULTS.add(name + "：交易窗开着，搭话窗没收起（" + talk + "）");
            }
            if (shop.height() < COUNTER_LOWEST) {
                FAULTS.add(name + "：交易窗被挤扁了（" + shop + "）");
            }
        }

        /** 点交易窗标题栏右端的关窗钮；点不掉记一条毛病，改由程序关，后面的戏照拍。 */
        private void shut() {
            var shop = counter();
            double x = shop.x() + shop.width() - CLOSE_FROM_RIGHT;
            double y = shop.y() + CLOSE_FROM_TOP;
            context.getInput().setCursorPos(x * SCALE, y * SCALE);
            idle(SECOND / 2);
            context.runOnClient(client -> {
                var event = new MouseButtonEvent(x, y, new MouseButtonInfo(GLFW.GLFW_MOUSE_BUTTON_LEFT, 0));
                client.gui.screen().mouseClicked(event, false /* doubleClick */);
                client.gui.screen().mouseReleased(event);
            });
            idle(SECOND / 4);
            if (counter() != null) {
                FAULTS.add(name + "：点交易窗的关窗钮（" + x + "," + y + "）没关掉");
                context.runOnClient(client -> {
                    var windows = InventoryUiClient.runtime().workspace().windows();
                    windows.snapshot().stream().filter(state -> state.key().windowType().equals(COUNTER) && !state.closed())
                            .forEach(state -> windows.close(state.key()));
                });
                frame();
            }
        }

        private void idle(int ticks) {
            for (int tick = 0; tick < ticks; tick++) {
                frame();
            }
        }

        private void until(String failure, Predicate<MinecraftServer> done) {
            for (int tick = 0; tick < LIMIT; tick++) {
                if (host.computeOnServer(done::test)) {
                    return;
                }
                frame();
            }
            throw new IllegalStateException(name + "：" + failure);
        }

        private void untilClient(String failure, Predicate<Minecraft> done) {
            for (int tick = 0; tick < LIMIT; tick++) {
                if (context.computeOnClient(done::test)) {
                    return;
                }
                frame();
            }
            throw new IllegalStateException(name + "：" + failure);
        }

        private void frame() {
            context.waitTick();
            long tick = host.computeOnServer(server -> {
                if (standIn != null) {
                    face(server);
                }
                if (onward != null && server.overworld().getEntity(villager) instanceof Mob mob) {
                    var brain = mob.getBrain();
                    var target = net.minecraft.core.BlockPos.containing(onward);
                    if (brain.getMemory(MemoryModuleType.WALK_TARGET)
                            .filter(walk -> walk.getTarget().currentBlockPosition().equals(target)).isEmpty()) {
                        brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(onward, STROLL, 1));
                    }
                }
                long now = server.overworld().getGameTime();
                var viewer = player(server);
                if (ServerPlayNetworking.canSend(viewer, BubblePayload.TYPE)) {
                    for (Spoken spoken : SPOKEN) {
                        if (now - spoken.tick() < BUBBLE_TICKS && server.overworld().getEntity(spoken.speaker()) != null) {
                            ServerPlayNetworking.send(viewer, new BubblePayload(spoken.speaker(), spoken.line()));
                        }
                    }
                }
                return now;
            });
            String file = String.format(Locale.ROOT, "frame-%05d.png", rows.size());
            context.runOnClient(client -> {
                aim(client);
                ClientFrames.capture(client, directory.resolve(file));
            });
            rows.add(String.format(Locale.ROOT, "%d\t%d\t%s", rows.size(), tick, beat));
        }

        /** 替身没有客户端：转头由服务端替他转，每 tick 的处理也替他调（测试连接不在服务端的连接列表里）。 */
        private void face(MinecraftServer server) {
            var stand = talker(server);
            var target = server.overworld().getEntity(villager);
            if (stand == null || target == null) {
                return;
            }
            Vec3 face = target.getEyePosition().subtract(stand.getEyePosition());
            float toYaw = (float) Math.toDegrees(Math.atan2(-face.x, face.z));
            float toPitch = (float) -Math.toDegrees(Math.atan2(face.y, face.horizontalDistance()));
            boolean turning = beat.equals(TURNING);
            float yaw = turning ? Mth.approachDegrees(stand.getYRot(), toYaw, TURN) : toYaw;
            stand.setYRot(yaw);
            stand.setXRot(turning ? Mth.approach(stand.getXRot(), toPitch, TURN) : toPitch);
            stand.setYHeadRot(yaw);
            stand.doTick();
        }

        /** 没开窗时玩家一直看着他的脸；侧面的机位盯着两人开拍时站位的中间、头顶留出气泡的地方，村民走开也不跟。 */
        private void aim(Minecraft client) {
            var target = client.level.getEntity(villager);
            if (target == null || client.player == null) {
                return;
            }
            // 侧面那一遍本机玩家在机位后面背着身，不去看他。
            if (standIn == null && client.gui.screen() == null) {
                if (beat.equals(TURNING)) {
                    Vec3 face = target.getEyePosition().subtract(client.player.getEyePosition());
                    float toYaw = (float) Math.toDegrees(Math.atan2(-face.x, face.z));
                    float toPitch = (float) -Math.toDegrees(Math.atan2(face.y, face.horizontalDistance()));
                    client.player.setYRot(Mth.approachDegrees(client.player.getYRot(), toYaw, TURN));
                    client.player.setXRot(Mth.approach(client.player.getXRot(), toPitch, TURN));
                } else {
                    client.player.lookAt(Anchor.EYES, target.getEyePosition());
                }
            }
            var stand = client.level.getEntity(camera);
            if (stand == null) {
                return;
            }
            Vec3 middle = spot.add(mark).scale(0.5).add(0, 1.35, 0);
            Vec3 view = middle.subtract(stand.getEyePosition());
            float yaw = (float) Math.toDegrees(Math.atan2(-view.x, view.z));
            float pitch = (float) -Math.toDegrees(Math.atan2(view.y, view.horizontalDistance()));
            stand.snapTo(stand.getX(), stand.getY(), stand.getZ(), yaw, pitch);
            stand.setYHeadRot(yaw);
            if (stand instanceof LivingEntity living) {
                living.yHeadRotO = yaw;
            }
            stand.yRotO = yaw;
            stand.xRotO = Mth.clamp(pitch, -90, 90);
        }
    }
}
