import { remoteConfig } from '../../build/remote-config.js'

export default remoteConfig({
  appCode: 'data-bi',
  port: 3005,
  appDir: new URL('.', import.meta.url)
})
