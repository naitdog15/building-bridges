package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

/** Implemented by the reactor controller through the controller-state mixin: the controller's weave state, null until its first server tick. */
public interface WeaveCtxHolder {
    ControllerCtx buildingbridges$weaveCtx();
}
