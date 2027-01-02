export const join = (...parts) => parts.filter((p) => p !== '').join('/').replace(/\/+/g, '/')
