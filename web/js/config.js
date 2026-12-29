/* Silly Player web configuration.
 *
 * These are the PUBLIC defaults: renamed themes, no prefilled server
 * (defaults to this site's own origin, where the self-hosting docs put
 * the Navidrome proxy, relay and web player behind one domain), and
 * generic partner wording.
 *
 * A personal deployment overwrites this file in the served www/ copy
 * only (never in the repo) with its own values, e.g.:
 *   window.PLAYER_CONFIG = {
 *     nameVariant: 'personal',          // original theme names
 *     appName: 'Navidrome Player',
 *     defaultServer: 'https://music.example.com',
 *     partnerName: 'Partner',
 *     ltUrl: 'wss://player.example.com/sync',
 *     discoveryLabel: 'Discovery'
 *   };
 */
window.PLAYER_CONFIG = {
  nameVariant: 'public',
  appName: 'Silly Player',
  defaultServer: '',
  partnerName: '',
  ltUrl: '',
  discoveryLabel: 'Discovery'
};
