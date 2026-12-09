package dev.bakaru.affixoptimizer.pob;

import java.util.List;

/**
 * What PoB calculates for passive tree changes.
 *
 * @param base   stats with the tree as it is
 * @param add    nodes not allocated yet that can be reached, each with the stats after taking its whole path
 * @param remove allocated nodes that can be taken out alone (nothing else hangs from them), with the stats after
 * @param points passive points used and available
 */
public record PassiveReport(BuildStats base, List<NodeOption> add, List<NodeOption> remove, PassivePoints points) {

    public PassiveReport {
        add = add == null ? List.of() : List.copyOf(add);
        remove = remove == null ? List.of() : List.copyOf(remove);
    }

    /**
     * @param id       PoB node id
     * @param name     node name
     * @param type     Normal, Notable, Keystone, Socket...
     * @param stats    the node's text, one line per stat
     * @param distance points needed to get it, path included (0 for a removal)
     * @param path     the nodes taken on the way, closest first, without the node itself
     * @param result   stats of the build after the change
     */
    public record NodeOption(int id, String name, String type, List<String> stats, int distance, List<String> path,
                             BuildStats result) {

        public NodeOption {
            stats = stats == null ? List.of() : List.copyOf(stats);
            path = path == null ? List.of() : List.copyOf(path);
        }
    }
}
