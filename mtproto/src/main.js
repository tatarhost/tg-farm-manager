import { TelegramClient } from "teleproto";
import { StringSession } from "teleproto/sessions";
import QRCode from "qrcode";

declare const __TG_API_ID__: string;
declare const __TG_API_HASH__: string;

let client = null;
let sessionText = "";
let pending = new Map();
const peers = new Map();

function emit(type, payload = {}) {
  try {
    if (window.AndroidBridge && typeof window.AndroidBridge.emit === "function") {
      window.AndroidBridge.emit(JSON.stringify({ type, ...payload }));
    }
  } catch (_) {}
}

function promptValue(kind, title) {
  emit("auth_prompt", { kind, title });
  return new Promise((resolve, reject) => {
    pending.set(kind, { resolve, reject });
  });
}

function cleanError(error) {
  return String(error?.message || error || "Неизвестная ошибка")
    .replace(/\s+/g, " ")
    .slice(0, 500);
}

function chatKind(entity) {
  if (entity?.bot) return "bot";
  if (entity?.broadcast) return "channel";
  if (entity?.megagroup || entity?.className === "Chat") return "group";
  return "private";
}

function entityTitle(entity, dialog) {
  return dialog?.title || entity?.title ||
    [entity?.firstName, entity?.lastName].filter(Boolean).join(" ") ||
    entity?.username || "Telegram";
}

async function publishDialogs() {
  if (!client) return;
  const dialogs = await client.getDialogs({ limit: 100 });
  const result = [];
  for (const dialog of dialogs) {
    const entity = dialog.entity || dialog;
    const id = String(dialog.id ?? entity.id);
    peers.set(id, entity);
    result.push({
      id,
      title: entityTitle(entity, dialog),
      kind: chatKind(entity),
      unreadCount: Number(dialog.unreadCount || 0),
      lastMessage: String(dialog.message?.message || dialog.message?.text || "")
    });
  }
  emit("dialogs", { items: result });
}

async function publishMessages(id) {
  const entity = peers.get(String(id)) || await client.getInputEntity(Number(id));
  peers.set(String(id), entity);
  const items = await client.getMessages(entity, { limit: 40 });
  emit("messages", {
    chatId: String(id),
    items: Array.from(items).map(message => ({
      id: String(message.id),
      text: String(message.message || message.text || ""),
      outgoing: Boolean(message.out),
      date: Number(message.date instanceof Date ? message.date.getTime() / 1000 : message.date || 0)
    }))
  });
}

async function startClient(savedSession) {
  try {
    emit("state", { state: "connecting" });
    sessionText = savedSession || "";
    const apiId = Number(__TG_API_ID__);
    const apiHash = String(__TG_API_HASH__ || "");
    if (!Number.isInteger(apiId) || apiId <= 0 || !apiHash) throw new Error("API-ключи не заданы в Secrets GitHub Actions.");
    client = new TelegramClient(new StringSession(sessionText), apiId, apiHash, {
      connectionRetries: 5,
      autoReconnect: true
    });

    if (sessionText) {
      await client.start({
        phoneNumber: () => promptValue("phone", "Номер телефона"),
        phoneCode: () => promptValue("code", "Код подтверждения"),
        password: () => promptValue("password", "Пароль двухэтапной проверки"),
        emailAddress: () => promptValue("email", "Почта для входа"),
        emailVerification: () => promptValue("email_code", "Код из почты"),
        firstAndLastNames: async () => {
          const raw = await promptValue("names", "Имя и фамилия");
          const values = JSON.parse(raw);
          return [String(values[0] || ""), String(values[1] || "")];
        },
        onError: error => emit("error", { message: cleanError(error) })
      });
    } else {
      await client.connect();
      await client.signInUserWithQrCode({ apiId, apiHash }, {
        qrCode: async ({ token, expires }) => {
          const loginUrl = `tg://login?token=${token.toString("base64url")}`;
          const dataUrl = await QRCode.toDataURL(loginUrl, { width: 280, margin: 2, errorCorrectionLevel: "M" });
          emit("qr", { dataUrl, expires });
          emit("state", { state: "qr" });
        },
        password: () => promptValue("password", "Пароль двухэтапной проверки"),
        onError: error => emit("error", { message: cleanError(error) })
      });
    }

    sessionText = client.session.save();
    emit("session", { value: sessionText });
    emit("state", { state: "ready" });
    await publishDialogs();
    emit("connected", { user: "Telegram" });
  } catch (error) {
    emit("error", { message: cleanError(error) });
    emit("state", { state: "not_started" });
  }
}

window.TelegramEngine = {
  connect(savedSession) {
    if (client) return;
    startClient(savedSession || "");
  },
  provide(kind, value) {
    const request = pending.get(kind);
    if (!request) return;
    pending.delete(kind);
    request.resolve(String(value));
  },
  async refreshDialogs() {
    try { await publishDialogs(); }
    catch (error) { emit("error", { message: cleanError(error) }); }
  },
  async openChat(id) {
    try { await publishMessages(String(id)); }
    catch (error) { emit("error", { message: cleanError(error) }); }
  },
  async sendText(id, text) {
    try {
      const entity = peers.get(String(id)) || await client.getInputEntity(Number(id));
      await client.sendMessage(entity, { message: String(text) });
      await publishMessages(String(id));
      await publishDialogs();
    } catch (error) { emit("error", { message: cleanError(error) }); }
  },
  async searchAndOpen(username) {
    try {
      const entity = await client.getEntity(String(username).replace(/^@/, ""));
      const id = String(entity.id);
      peers.set(id, entity);
      emit("dialogs", { items: [{ id, title: entityTitle(entity), kind: chatKind(entity), unreadCount: 0, lastMessage: "" }] });
      await publishMessages(id);
    } catch (error) { emit("error", { message: cleanError(error) }); }
  },
  async archiveChat(id) {
    try {
      const peer = peers.get(String(id)) || await client.getInputEntity(Number(id));
      await client.editPeerFolders(peer, 1);
      await publishDialogs();
    } catch (error) { emit("error", { message: cleanError(error) }); }
  },
  async muteChat(id, mute) {
    try {
      const peer = peers.get(String(id)) || await client.getInputEntity(Number(id));
      await client.updateNotifySettings(peer, {
        muteUntil: mute ? Math.floor(Date.now() / 1000) + 31536000 : 0
      });
      emit("notice", { message: mute ? "Уведомления отключены" : "Уведомления включены" });
    } catch (error) { emit("error", { message: cleanError(error) }); }
  },
  close() {
    for (const item of pending.values()) item.reject(new Error("Подключение закрыто"));
    pending.clear();
    if (client) client.disconnect().catch(() => {});
    client = null;
  }
};

emit("bridge_ready");
