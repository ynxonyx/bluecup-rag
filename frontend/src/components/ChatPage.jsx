import { useEffect, useRef, useState } from 'react';
import ConversationSidebar from './ConversationSidebar.jsx';
import Chat from './Chat.jsx';
import {
  deleteConversation,
  getConversationMessages,
  listConversations,
  listDocuments,
  streamQuery,
} from '../api.js';

function toUiMessage(m) {
  if (m.role === 'user') {
    return { id: `s-${m.id}`, role: 'user', question: m.content };
  }
  return { id: `s-${m.id}`, role: 'assistant', answer: m.content, sources: m.sources || [] };
}

export default function ChatPage({ onGoAdmin }) {
  const idRef = useRef(1);
  const nextId = () => idRef.current++;
  const activeIdRef = useRef(null);
  const timerRef = useRef(null);

  const [conversations, setConversations] = useState([]);
  const [activeId, setActiveId] = useState(null);
  const [messages, setMessages] = useState([]);
  const [asking, setAsking] = useState(false);
  const [loadingConversation, setLoadingConversation] = useState(false);
  const [docs, setDocs] = useState([]);

  useEffect(() => {
    activeIdRef.current = activeId;
  }, [activeId]);

  useEffect(() => {
    listDocuments().then(setDocs).catch(() => {});
    listConversations()
      .then((list) => {
        setConversations(list);
        if (list.length > 0) openConversation(list[0].id);
      })
      .catch(() => {});
    return () => {
      if (timerRef.current) clearInterval(timerRef.current);
    };
  }, []);

  async function refreshConversations() {
    try {
      const list = await listConversations();
      setConversations(list);
    } catch {
      // keep current list on refresh failure
    }
  }

  async function openConversation(id) {
    if (asking) return;
    activeIdRef.current = id;
    setActiveId(id);
    setLoadingConversation(true);
    try {
      const list = await getConversationMessages(id);
      if (activeIdRef.current === id) {
        setMessages(list.map(toUiMessage));
      }
    } catch (err) {
      if (activeIdRef.current === id) {
        setMessages([{ id: nextId(), role: 'error', error: err.message || '加载对话失败' }]);
      }
    } finally {
      setLoadingConversation(false);
    }
  }

  function handleNewConversation() {
    if (asking) return;
    activeIdRef.current = null;
    setActiveId(null);
    setMessages([]);
  }

  async function handleDeleteConversation(id) {
    if (asking) return;
    if (!window.confirm('删除这条对话记录？删除后无法恢复。')) return;
    try {
      await deleteConversation(id);
      const list = await listConversations();
      setConversations(list);
      if (activeIdRef.current === id) {
        activeIdRef.current = null;
        setActiveId(null);
        setMessages([]);
      }
    } catch (err) {
      if (activeIdRef.current === id) {
        setMessages((prev) => [
          ...prev,
          { id: nextId(), role: 'error', error: err.message || '删除对话失败' },
        ]);
      }
    }
  }

  async function handleAsk(question) {
    const targetId = activeIdRef.current;
    const assistantId = nextId();
    setMessages((prev) => [
      ...prev,
      { id: nextId(), role: 'user', question },
      { id: assistantId, role: 'assistant', answer: '', sources: [], streaming: true },
    ]);
    setAsking(true);

    const stream = { target: '', shown: '', finalEvent: null };
    let settled = false;
    let gotDone = false;

    const stopTimer = () => {
      if (timerRef.current) {
        clearInterval(timerRef.current);
        timerRef.current = null;
      }
    };

    const finish = async (event) => {
      if (settled) return;
      settled = true;
      stopTimer();
      setMessages((prev) =>
        prev.map((m) =>
          m.id === assistantId
            ? { ...m, answer: event.answer, sources: event.sources || [], streaming: false }
            : m
        )
      );
      await refreshConversations();
      setAsking(false);
    };

    const tick = () => {
      const remaining = stream.target.length - stream.shown.length;
      if (remaining <= 0) {
        stopTimer();
        if (stream.finalEvent) {
          const event = stream.finalEvent;
          stream.finalEvent = null;
          finish(event);
        }
        return;
      }
      const step = remaining > 120 ? Math.ceil(remaining / 24) : remaining > 30 ? 4 : remaining > 8 ? 2 : 1;
      stream.shown = stream.target.slice(0, stream.shown.length + step);
      const snapshot = stream.shown;
      setMessages((prev) =>
        prev.map((m) => (m.id === assistantId ? { ...m, answer: snapshot } : m))
      );
      if (stream.shown.length >= stream.target.length && stream.finalEvent) {
        const event = stream.finalEvent;
        stream.finalEvent = null;
        stopTimer();
        finish(event);
      }
    };

    const ensureTimer = () => {
      if (!timerRef.current) {
        timerRef.current = setInterval(tick, 16);
      }
    };

    try {
      await streamQuery(question, targetId, {
        onMeta: (event) => {
          if (targetId == null && event.conversationId != null) {
            activeIdRef.current = event.conversationId;
            setActiveId(event.conversationId);
          }
        },
        onDelta: (content) => {
          if (!content) return;
          stream.target += content;
          ensureTimer();
        },
        onDone: (event) => {
          gotDone = true;
          if (event.answer) stream.target = event.answer;
          if (stream.shown.length >= stream.target.length) {
            finish(event);
          } else {
            stream.finalEvent = event;
            ensureTimer();
          }
        },
      });
      if (!gotDone && !settled) {
        throw new Error('响应意外中断，请重试');
      }
    } catch (err) {
      if (settled) return;
      settled = true;
      stopTimer();
      setMessages((prev) => {
        const kept = prev.filter((m) => m.id !== assistantId || m.answer);
        const updated = kept.map((m) =>
          m.id === assistantId ? { ...m, streaming: false } : m
        );
        return [...updated, { id: nextId(), role: 'error', error: err.message || '请求失败' }];
      });
      setAsking(false);
    }
  }

  const totalChunks = docs.reduce((sum, d) => sum + d.chunksCount, 0);
  const activeConversation = conversations.find((c) => c.id === activeId);

  return (
    <div className="app-shell">
      <ConversationSidebar
        conversations={conversations}
        activeId={activeId}
        asking={asking}
        onNew={handleNewConversation}
        onSelect={openConversation}
        onDelete={handleDeleteConversation}
        onGoAdmin={onGoAdmin}
      />
      <Chat
        messages={messages}
        asking={asking}
        loading={loadingConversation}
        title={activeConversation?.title || '知识问答'}
        hasDocs={docs.length > 0}
        totalChunks={totalChunks}
        onAsk={handleAsk}
      />
    </div>
  );
}
