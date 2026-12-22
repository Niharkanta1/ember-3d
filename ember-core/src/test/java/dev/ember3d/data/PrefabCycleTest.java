package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import org.junit.jupiter.api.Test;

/** Files that cannot be a prefab with children say which child and why (F3-105). */
class PrefabCycleTest extends PrefabTestWorld {

    private java.util.List<String> problems(String id) {
        PrefabException e = catchThrowableOfType(PrefabException.class, () -> prefabs.spawn(world, id, 0f, 0f, 0f));
        assertThat(world.entityCount()).isZero();
        return e.problems();
    }

    private void put(String id, String children) {
        assets.put(id, ("{ 'version': 1, 'components': {}, 'children': " + children + " }").replace('\'', '"'));
    }

    @Test
    void aPrefabThatContainsItself() {
        put("self", "[ { 'name': 'again', 'prefab': 'self' } ]");
        assertThat(problems("self")).containsExactly("prefabs/self.json, child \"again\": prefab \"self\" contains itself "
                + "(self > self)");
        put("a", "[ { 'name': 'b', 'prefab': 'b' } ]");
        put("b", "[ { 'name': 'c', 'children': [ { 'name': 'a', 'prefab': 'a' } ] } ]");
        assertThat(problems("a")).containsExactly("prefabs/a.json, child \"b\": prefabs/b.json, child \"c/a\": "
                + "prefab \"a\" contains itself (a > b > a)");
        put("b", "[]");   // repaired
        assets.generation++;
        prefabs.spawn(world, "a", 0f, 0f, 0f);
        assertThat(world.entityCount()).isEqualTo(2);
    }

    @Test
    void namesAreCheckedAmongBrothers() {
        put("p", "[ { 'name': 'x' }, { 'name': 'x' }, { 'name': 'a/b' }, { 'name': 'a.b' }, { 'name': 'Health' }, {},"
                + " { 'name': 'y', 'children': [ { 'name': 'x' }, { 'nam': 'z' } ] } ]");
        assertThat(problems("p")).containsExactly(
                "prefabs/p.json, child \"x\": another child has the same name",
                "prefabs/p.json, child \"a/b\": a name must not be empty or have a / or a dot",
                "prefabs/p.json, child \"a.b\": a name must not be empty or have a / or a dot",
                "prefabs/p.json, child \"Health\": this is the name of a component",
                "prefabs/p.json: children[5] of the root needs a \"name\"",
                "prefabs/p.json: children[1] of \"y\" needs a \"name\"");
    }

    @Test
    void aNestedPrefabsChildrenCountToo() {
        put("p", "[ { 'name': 's', 'prefab': 'sign', 'children': [ { 'name': 'nail' }, { 'name': 'more' } ] } ]");
        assertThat(problems("p")).containsExactly("prefabs/p.json, child \"s/nail\": another child has the same name");
    }

    @Test
    void whatAChildMaySay() {
        put("p", "[ { 'name': 'a', 'prefab': 'sign', 'components': {} }, { 'name': 'b', 'set': {} },"
                + " { 'name': 'c', 'prefab': 'gone' }, { 'name': 'd', 'position': [1, 2] }, { 'name': 'e', 'colour': 1 },"
                + " { 'name': 'f', 'prefab': 'sign', 'set': { 'nut.Coin.value': 1 } },"
                + " { 'name': 'g', 'components': { 'Coin': { 'worth': 1 } } } ]");
        assertThat(problems("p")).hasSize(7).satisfiesExactly(
                a -> assertThat(a).contains("child \"a\": has both \"prefab\" and \"components\""),
                b -> assertThat(b).contains("child \"b\": \"set\" needs a \"prefab\""),
                c -> assertThat(c).contains("child \"c\": Unknown prefab \"gone\""),
                d -> assertThat(d).contains("child \"d\": position: "),
                e -> assertThat(e).contains("child \"e\": unknown field \"colour\""),
                f -> assertThat(f).contains("child \"f\": \"nut.Coin.value\": prefab \"sign\" has no child \"nut\""),
                g -> assertThat(g).contains("child \"g\": Coin: unknown field \"worth\""));
        assets.put("q", "{ \"version\": 1, \"components\": {}, \"children\": {} }");
        assertThat(problems("q")).containsExactly("prefabs/q.json: \"children\" must be a list ([ ... ])");
    }
}
