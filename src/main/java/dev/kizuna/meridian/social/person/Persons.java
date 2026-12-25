package dev.kizuna.meridian.social.person;

import com.google.gson.JsonParser;
import dev.kizuna.meridian.social.SocialMod;
import java.io.IOException;
import java.io.Reader;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.Mob;
import org.slf4j.LoggerFactory;

/**
 * 人物登记表。数据包里的开服和 {@code /reload} 时读，一份写错只跳过那一份；代码里登记的一直在，同名时压过数据包的。
 * 认人的先后：宿主指到这个人身上的（实体标签）、再是数据包里按种类和职业认的。小孩不认。
 */
public final class Persons {
    private static final String DIRECTORY = "social/person";
    private static final String SUFFIX = ".json";
    /** 实体标签：后接人物名。随实体存盘，重进服还认得。 */
    public static final String TAG = "meridian_social.person=";
    private static final Map<Identifier, Person> DEFINED = new ConcurrentHashMap<>();
    private static volatile Map<Identifier, Person> loaded = Map.of();
    private static volatile List<Person> matching = List.of();
    private static final List<Predicate<Mob>> RESERVED = new CopyOnWriteArrayList<>();

    private Persons() { }

    public static void load(MinecraftServer server) {
        var found = new LinkedHashMap<Identifier, Person>();
        var resources = server.getResourceManager().listResources(DIRECTORY, path -> path.getPath().endsWith(SUFFIX));
        resources.forEach((file, resource) -> {
            String path = file.getPath();
            var id = Identifier.fromNamespaceAndPath(file.getNamespace(),
                    path.substring(DIRECTORY.length() + 1, path.length() - SUFFIX.length()));
            try (Reader reader = resource.openAsReader()) {
                found.put(id, Person.parse(id, GsonHelper.convertToJsonObject(JsonParser.parseReader(reader), "person")));
            } catch (IOException | RuntimeException broken) {
                LoggerFactory.getLogger(SocialMod.MOD_ID).error("跳过写坏的人物登记 {}", file, broken);
            }
        });
        loaded = Map.copyOf(found);
        // 细的排前面；同样细的按名字，认出来的每次都是同一位。
        matching = found.values().stream().filter(person -> person.match().isPresent())
                .sorted(Comparator.comparingInt((Person person) -> -person.match().get().weight())
                        .thenComparing(Person::id))
                .toList();
    }

    /** 各仓在初始化时登记自带说话方式的人物。 */
    public static void define(Person person) {
        DEFINED.put(person.id(), person);
    }

    public static Optional<Person> get(Identifier id) {
        Person defined = DEFINED.get(id);
        return defined != null ? Optional.of(defined) : Optional.ofNullable(loaded.get(id));
    }

    /** 把这个人指成某位人物；再指一次换成新的。 */
    public static void assign(Mob mob, Identifier person) {
        unassign(mob);
        mob.addTag(TAG + person);
    }

    public static void unassign(Mob mob) {
        List.copyOf(mob.entityTags()).stream().filter(tag -> tag.startsWith(TAG)).forEach(mob::removeTag);
    }

    /**
     * 有主的人：别的仓自己接他的右键、自己管他说什么（货郎），按种类认人时跳过他；{@link #assign} 指了名的不受影响。
     * 每次右键、每次盯着看都会问，要答得快。
     */
    public static void reserve(Predicate<Mob> reserved) {
        RESERVED.add(reserved);
    }

    /** 这个人是哪位人物；不是可以搭话的人为空。 */
    public static Optional<Person> of(Mob mob) {
        for (String tag : mob.entityTags()) {
            if (tag.startsWith(TAG)) {
                Identifier id = Identifier.tryParse(tag.substring(TAG.length()));
                // 指了人物却查不到（数据包撤了）：不再往下按种类认，免得一位有名有姓的人说起庄户人的话。
                return id == null ? Optional.empty() : get(id);
            }
        }
        if (mob.isBaby()) {
            return Optional.empty();
        }
        for (Predicate<Mob> reserved : RESERVED) {
            if (reserved.test(mob)) {
                return Optional.empty();
            }
        }
        for (Person person : matching) {
            if (person.match().get().fits(mob)) {
                return Optional.of(person);
            }
        }
        return Optional.empty();
    }
}
