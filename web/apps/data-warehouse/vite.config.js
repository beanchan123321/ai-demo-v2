import { remoteConfig } from '../../build/remote-config.js'

export default remoteConfig({
  appCode: 'data-warehouse',
  port: 3004,
  appDir: new URL('.', import.meta.url)
})
