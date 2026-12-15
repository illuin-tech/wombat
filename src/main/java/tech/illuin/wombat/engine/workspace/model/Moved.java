package tech.illuin.wombat.engine.workspace.model;

import java.util.List;

/**
 * The environments and simulations a move took to another workspace, by id.
 */
public record Moved(
    List<String> environments,
    List<String> simulations
) {}
