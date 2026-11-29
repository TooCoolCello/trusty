package com.trusty.mixin;

import com.farcr.treephysics.api.manager.ServerTreeManager;
import com.farcr.treephysics.api.manager.TreeData;
import com.trusty.Xp;
import dev.ryanhcode.sable.sublevel.SubLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Tree Physics fells a whole tree from the one log the player cuts: the rest moves off as a falling sub-level without a
// break event per log, so an axe would earn a single block's XP per tree. setTree runs once per felled tree, inside the
// cut log's break event, and counts the tree's logs (TreeData.logs, filled in by setTree itself, hence RETURN); Xp adds
// them to that break. Skipped when Tree Physics isn't installed.
@Pseudo
@Mixin(targets = "com.farcr.treephysics.api.manager.ServerTreeManager", remap = false)
public abstract class TreePhysicsLogsMixin {
    @Inject(method = "setTree", at = @At("RETURN"), require = 1)
    private void trusty$countLogs(SubLevel subLevel, CallbackInfo ci) {
        TreeData tree = ((ServerTreeManager) (Object) this).getTreeData(subLevel);
        if (tree != null) Xp.felled(tree.logs);
    }
}
