package de.decode.bluemapplayermodels;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class EntityTypeRulesSelfTest {
    public static void main(String[] args) {
        Set<String> models = Set.of("minecraft:cow", "minecraft:mule", "minecraft:pufferfish_big");
        List<String> warnings = new ArrayList<>();

        EntityTypeRules defaults = EntityTypeRules.of(List.of(), false, List.of(), models::contains, warnings::add);
        require(defaults.publishes("quark:stoneling") && defaults.publishes("minecraft:item"),
            "defaults filtered a type");
        require(!defaults.hasAliases() && defaults.browserAliases().size() == 0, "defaults have aliases");
        require(defaults.modelKey("minecraft:pufferfish").equals("minecraft:pufferfish_big"),
            "built-in alias is missing");
        require(warnings.isEmpty(), "defaults warned");

        List<String> excluded = List.of(" adpother:purified_air ", "Quark:*", "bad id", "*", "x:../y");
        List<String> aliases = List.of(
            "vinery:mule=minecraft:mule",
            "biomesoplenty:boat = minecraft:boat ; biomesoplenty:entity/boat/fir",
            "example:fish=pufferfish",
            "missing-separator",
            "a:b=c:d;",
            "a:b=c:d;e:f;g"
        );
        EntityTypeRules rules = EntityTypeRules.of(excluded, false, aliases, models::contains, warnings::add);
        require(!rules.publishes("adpother:purified_air"), "exact exclusion failed");
        require(!rules.publishes("quark:stoneling") && !rules.publishes("quark:toretoise"),
            "namespace exclusion failed");
        require(rules.publishes("quarkish:thing") && rules.publishes("minecraft:cow"),
            "exclusion matched too much");
        require(warnings.size() == 1, "malformed entries were not reported once");
        for (String malformed : List.of("bad id", "\"*\"", "x:../y", "missing-separator", "a:b=c:d;\"", "e:f;g")) {
            require(warnings.get(0).contains(malformed), "malformed entry not reported: " + malformed);
        }
        require(rules.modelKey("vinery:mule").equals("minecraft:mule"), "alias model is wrong");
        require(rules.modelKey("example:fish").equals("minecraft:pufferfish_big"), "aliased built-in is wrong");
        require(rules.browserAliases().toString().equals(
            "{\"vinery:mule\":{\"model\":\"minecraft:mule\"},"
                + "\"biomesoplenty:boat\":{\"model\":\"minecraft:boat\","
                + "\"texture\":\"biomesoplenty:entity/boat/fir\"},"
                + "\"example:fish\":{\"model\":\"minecraft:pufferfish\"}}"
        ), "browser aliases are wrong: " + rules.browserAliases());
        require(rules.sameSource(excluded, false, aliases) && !rules.sameSource(excluded, true, aliases),
            "source comparison is wrong");

        EntityTypeRules strict = EntityTypeRules.of(
            List.of("minecraft:mule"), true, aliases, models::contains, warnings::add
        );
        require(strict.publishes("minecraft:cow") && strict.publishes("vinery:mule")
                && strict.publishes("minecraft:pufferfish") && strict.publishes("example:fish"),
            "types with a model were filtered");
        require(!strict.publishes("minecraft:item") && !strict.publishes("biomesoplenty:boat")
                && !strict.publishes("quark:stoneling"),
            "types without a model were published");
        require(!strict.publishes("minecraft:mule"), "exclusion did not win over requireModel");
        System.out.println("EntityTypeRules self-test passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
