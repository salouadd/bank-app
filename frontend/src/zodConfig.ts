import { z } from 'zod'

// zod v4 teste au premier usage si eval / new Function est permis (compilation JIT des schémas).
// La CSP (script-src 'self', sans 'unsafe-eval') le refuse : chaque page émettait une violation CSP.
// Mode "jitless" : validation identique, sans ce test. Importé en premier dans main.tsx, avant tout schéma.
z.config({ jitless: true })
