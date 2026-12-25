/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** 接口基址，默认 /api（见 .env.example） */
  readonly VITE_API_BASE_URL?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
