package dev.kizuna.meridian.social.rules;

import java.util.Arrays;
import java.util.Optional;

/** 性格：胆小的见了亮着的兵器就往后缩，平常的和胆大的不当回事。 */
public enum Temper {
    TIMID("timid"), PLAIN("plain"), BOLD("bold");

    public final String key;

    Temper(String key) {
        this.key = key;
    }

    public static Optional<Temper> of(String key) {
        return Arrays.stream(values()).filter(temper -> temper.key.equals(key)).findFirst();
    }
}
