import { remoteConfig } from '../../build/remote-config.js';

export default remoteConfig({
  appCode: 'kb',
  port: 3007,
  appDir: new URL('.', import.meta.url)
});
