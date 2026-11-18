package com.astra.pm.workspace;

public enum WorkspaceRole {
    OWNER(4), ADMIN(3), PM(2), MEMBER(1), VIEWER(0);

    private final int level;

    WorkspaceRole(int level) {
        this.level = level;
    }

    public int level() {
        return level;
    }

    public boolean atLeast(WorkspaceRole other) {
        return this.level >= other.level;
    }

    public boolean canManage() {
        return atLeast(ADMIN);
    }

    public boolean canPlan() {
        return atLeast(PM);
    }

    public boolean canEdit() {
        return atLeast(MEMBER);
    }
}
