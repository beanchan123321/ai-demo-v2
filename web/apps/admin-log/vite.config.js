import { remoteConfig } from '../../build/remote-config.js'

export default remoteConfig({
  appCode: 'admin-log',
  port: 3003,
  appDir: new URL('.', import.meta.url)
})
