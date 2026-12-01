import { remoteConfig } from '../../build/remote-config.js';

export default remoteConfig({
  appCode: 'agent',
  port: 3008,
  appDir: new URL('.', import.meta.url)
});
