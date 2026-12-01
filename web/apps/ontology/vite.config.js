import { remoteConfig } from '../../build/remote-config.js';

export default remoteConfig({
  appCode: 'ontology',
  port: 3009,
  appDir: new URL('.', import.meta.url)
});
