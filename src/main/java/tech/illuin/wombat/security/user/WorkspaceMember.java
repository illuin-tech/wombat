package tech.illuin.wombat.security.user;

import java.time.Instant;

/**
 * A user holding a role on a workspace.
 *
 * @param role a {@link tech.illuin.wombat.security.WorkspaceRole#value()}
 */
public record WorkspaceMember(
    String userId,
    String name,
    String email,
    String role,
    Instant grantedAt
) {}
