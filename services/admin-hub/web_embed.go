package adminhub

import "embed"

// HubFS embeds the unified admin hub console assets into the binary.
//
//go:embed web/hub/index.html web/hub/styles.css web/hub/app.js
var HubFS embed.FS
