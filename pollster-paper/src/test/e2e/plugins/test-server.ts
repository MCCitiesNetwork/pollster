import { definePlugin } from '@plugwright/runner';
import type { DialogHolder } from '../tests/dialogs.js';

/**
 * Lets specs read and click dialogs on the 26.3 test server.
 *
 * The bots speak 26.3 natively through the MCCitiesNetwork plugwright, mineflayer and
 * minecraft-data forks, so the server needs no protocol translation.
 *
 * mineflayer does not track dialogs. Each `show_dialog` packet is kept on the bot as
 * `lastDialog` (the decoded NBT) with its arrival time, and `clear_dialog` empties it, so specs can wait for a dialog
 * and click its buttons (see tests/dialogs.ts).
 */

/**
 * minecraft-data describes custom_click_action's payload as a present flag plus NBT, but the game
 * reads a varint length followed by the tag, so the stock serializer gets the bot kicked with
 * "Failed to decode packet". This redeclares the payload as a length-prefixed buffer; dialogs.ts
 * fills it with anonymous NBT. Keyed by protocol major version, as minecraft-protocol merges it.
 */
const CUSTOM_PACKETS = {
    '26.3': {
        types: {
            packet_common_custom_click_action: ['container', [
                { name: 'id', type: 'string' },
                { name: 'nbt', type: ['buffer', { countType: 'varint' }] },
            ]],
        },
    },
};

export default definePlugin({
    name: 'test-server',

    setup({ session }) {
        const createBot = session.createBot.bind(session);
        session.createBot = (options) => {
            const bot = createBot(options);
            // Read each time the client changes protocol state, so it is in place before play.
            (bot._client as unknown as { customPackets: unknown }).customPackets = CUSTOM_PACKETS;
            const holder = bot as unknown as DialogHolder;
            holder.lastDialog = null;
            holder.lastDialogAt = 0;
            bot._client.on('show_dialog', (packet: { dialog: DialogHolder['lastDialog'] }) => {
                holder.lastDialog = packet.dialog;
                holder.lastDialogAt = Date.now();
            });
            bot._client.on('clear_dialog', () => {
                holder.lastDialog = null;
            });
            return bot;
        };
    },
});
