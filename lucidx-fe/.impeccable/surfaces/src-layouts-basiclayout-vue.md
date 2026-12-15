---
version: 1
slug: 'src-layouts-basiclayout-vue'
primary_target: 'src/layouts/BasicLayout.vue'
related_targets:
  [
    'src/layouts/components/SidebarMenu.vue',
    'src/components/ui',
    'src/components/data',
    'src/views/system',
  ]
---

# LucidX Admin Shell

Mode: Operate. Primary target: `src/layouts/BasicLayout.vue`. Related targets: `src/layouts/components/SidebarMenu.vue`, `src/components/ui`, `src/components/data`, `src/components/patterns`, `src/views/system`.

Audience: platform and tenant administrators working in long desktop sessions. Job: manage tenants, users, roles and resources accurately and quickly. Constraints: preserve all routes, permissions, APIs, CRUD behavior, light/dark theme and responsive navigation.

## Direction contract

THESIS: A precise developer workspace built as a tinted frame around a white working sheet; reject the generic dark-sidebar plus blue-button admin template.

OWN-WORLD: `#f6f8f9` frame, `#ffffff` sheet, `#131416` ink, `#1b6c80` accent, `#e8eaec` hairlines. IBM Plex Sans for UI, IBM Plex Mono for IDs and codes. Tight 6–8px controls, 16px sheet corners, 24px grid, no resting shadows.

STORY: Administrators immediately identify the product and current workspace, scan the resource table, understand state and permissions, and complete the primary action without visual hunting.

FIRST VIEWPORT: 228px sidebar and 48px top bar share the tinted frame. A white sheet is inset 8px from the right and bottom with 24px padding. Breadcrumb, 22px noun title, one-line description and a near-black primary action lead into a compact filter row and a borderless, high-density table. The brand mark is a custom LucidX aperture, not a letter tile.

FORM: Framed Sheet Workspace; seed:e8bcf23dc97c48cc. Signature interaction: the active navigation item and current workspace remain spatially anchored while the sheet carries the work; IDs and permission codes receive deliberate monospace treatment.

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance
