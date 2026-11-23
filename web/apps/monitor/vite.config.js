import { remoteConfig } from '../../build/remote-config.js'

export default remoteConfig({
  appCode: 'monitor',
  port: 3006,
  appDir: new URL('.', import.meta.url)
})
