import { remoteConfig } from '../../build/remote-config.js'

export default remoteConfig({
  appCode: 'admin-api',
  port: 3002,
  appDir: new URL('.', import.meta.url)
})
