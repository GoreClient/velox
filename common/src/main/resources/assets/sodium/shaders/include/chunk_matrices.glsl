// Modified by Velox (a fork of Celeritas), 2026-12-17: the matrices in the VeloxFrame uniform block under VELOX_FRAME_UBO (-Dvelox.frameUbo).
#ifdef VELOX_FRAME_UBO
layout(std140) uniform VeloxFrame {
    // The projection matrix
    mat4 u_ProjectionMatrix;

    // The model-view matrix
    mat4 u_ModelViewMatrix;
};
#else
// The projection matrix
uniform mat4 u_ProjectionMatrix;

// The model-view matrix
uniform mat4 u_ModelViewMatrix;

#endif

// The model-view-projection matrix
#define u_ModelViewProjectionMatrix (uProjectionMatrix * u_ModelViewMatrix)
