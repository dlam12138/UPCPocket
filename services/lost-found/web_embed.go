package lostfound

import "embed"

// AdminFS embeds the responsive admin console assets directly into the server binary.
//
//go:embed web/admin/index.html web/admin/styles.css web/admin/app.js web/admin/hub-panel.js
var AdminFS embed.FS
