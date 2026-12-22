import { useEffect, useRef, useState } from 'react';
import { AlertIcon, ChevronIcon, LogoMark, SendIcon, SparkIcon, UserIcon } from './Icons.jsx';

const SUGGESTIONS = ['这份文档主要讲了什么？', '帮我总结核心要点', '文档里有哪些关键数据？'];

function splitParagraphs(text) {
  return String(text || '')
    .split(/\n{2,}/)
    .map((p) => p.trim())
    .filter(Boolean);
}

function SourceList({ sources }) {
  const [open, setOpen] = useState(false);
  if (!sources || sources.length === 0) return null;

  return (
    <div className="sources">
      <button
        className="sources-toggle"
        onClick={() => setOpen((v) => !v)}
        aria-expanded={open}
      >
        <span className="sources-label">参考来源</span>
        <span className="sources-count">{sources.length} 条片段</span>
        <span className={`sources-chevron${open ? ' is-open' : ''}`}><ChevronIcon size={14} /></span>
      </button>
      {open && (
        <ul className="source-list">
          {sources.map((s, i) => {
            const sim = Math.max(0, Math.min(1, Number(s.similarity) || 0));
            return (
              <li key={i} className="source-card">
                <div className="source-head">
                  <span className="source-file">{s.source}</span>
                  <span className="source-chip">片段 #{s.chunkIndex}</span>
                  <span className="source-sim">相似度 {(sim * 100).toFixed(1)}%</span>
                </div>
                <div className="sim-bar" aria-hidden="true">
                  <span style={{ width: `${sim * 100}%` }} />
                </div>
                <p className="source-content">{s.content}</p>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}

function AssistantBubble({ children }) {
  return (
    <div className="msg assistant">
      <div className="avatar assistant-avatar"><LogoMark size={34} /></div>
      <div className="bubble assistant-bubble">{children}</div>
    </div>
  );
}

function Message({ msg }) {
  if (msg.role === 'user') {
    return (
      <div className="msg user">
        <div className="bubble user-bubble">{msg.question}</div>
        <div className="avatar user-avatar" aria-label="用户头像">
          <UserIcon size={18} />
        </div>
      </div>
    );
  }
  if (msg.role === 'error') {
    return (
      <AssistantBubble>
        <div className="msg-error" role="alert">
          <AlertIcon size={16} />
          <div>
            <strong>请求没有成功</strong>
            <p>{msg.error}</p>
            <span>请确认后端已启动（localhost:8080）且接口可用。</span>
          </div>
        </div>
      </AssistantBubble>
    );
  }
  const hasSources = msg.sources && msg.sources.length > 0;
  const isStreaming = Boolean(msg.streaming);
  const paragraphs = splitParagraphs(msg.answer);
  return (
    <AssistantBubble>
      {isStreaming && paragraphs.length === 0 ? (
        <div className="typing">
          <span className="dots"><i /><i /><i /></span>
          <span>正在检索知识库并组织回答…</span>
        </div>
      ) : (
        <>
          <div className="answer-body">
            {paragraphs.map((p, i) => (
              <p key={i}>
                {p}
                {isStreaming && i === paragraphs.length - 1 && (
                  <span className="stream-cursor" aria-hidden="true" />
                )}
              </p>
            ))}
          </div>
          {!isStreaming && (
            hasSources ? (
              <SourceList sources={msg.sources} />
            ) : (
              <div className="no-source">知识库中未命中相关片段，此回答由模型基于通用知识生成。</div>
            )
          )}
        </>
      )}
    </AssistantBubble>
  );
}

function Welcome({ hasDocs, onSuggestion }) {
  return (
    <div className="welcome">
      <div className="welcome-mark"><LogoMark size={72} /></div>
      <h2>向知识库提问，冲一杯有依据的答案</h2>
      <p className="welcome-desc">
        小蓝杯 RAG 会先检索文档原文，再给出带出处的回答；每次对话都会自动保存，可以在左侧随时回看。
      </p>
      <div className="suggestion-list">
        {SUGGESTIONS.map((s) => (
          <button key={s} className="suggestion" onClick={() => onSuggestion(s)}>
            <SparkIcon size={14} />
            <span>{s}</span>
          </button>
        ))}
      </div>
      {!hasDocs && (
        <div className="welcome-tip">
          <span className="tip-dot" />
          知识库还是空的，先到「后台管理」上传一份 .txt / .md 文件再提问吧
        </div>
      )}
    </div>
  );
}

export default function Chat({ messages, asking, loading, title, hasDocs, totalChunks, onAsk }) {
  const [input, setInput] = useState('');
  const scrollRef = useRef(null);
  const inputRef = useRef(null);

  useEffect(() => {
    const el = scrollRef.current;
    if (el) el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' });
  }, [messages, asking]);

  function submit() {
    const q = input.trim();
    if (!q || asking || loading) return;
    setInput('');
    onAsk(q);
  }

  function handleKeyDown(e) {
    if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
      e.preventDefault();
      submit();
    }
  }

  const isEmpty = messages.length === 0;

  return (
    <main className="chat">
      <header className="chat-header">
        <div>
          <h1>{title}</h1>
          <p>基于已收录文档检索作答，并标注原文出处</p>
        </div>
      </header>

      <div className="chat-scroll" ref={scrollRef}>
        {loading ? (
          <div className="conversation-loading">
            <span className="dots"><i /><i /><i /></span>
            <span>正在加载对话记录…</span>
          </div>
        ) : isEmpty && !asking ? (
          <Welcome
            hasDocs={hasDocs}
            onSuggestion={(s) => {
              setInput(s);
              inputRef.current?.focus();
            }}
          />
        ) : (
          <div className="message-list">
            {messages.map((m) => (
              <Message key={m.id} msg={m} />
            ))}
            {asking && !messages.some((m) => m.streaming) && (
              <AssistantBubble>
                <div className="typing">
                  <span className="dots"><i /><i /><i /></span>
                  <span>正在检索知识库并组织回答…</span>
                </div>
              </AssistantBubble>
            )}
          </div>
        )}
      </div>

      <footer className="composer-wrap">
        <div className="composer">
          <textarea
            ref={inputRef}
            rows={1}
            placeholder={hasDocs ? '输入你的问题，向知识库提问…' : '可以先提问试试，或先到「后台管理」上传文档…'}
            value={input}
            onChange={(e) => setInput(e.target.value)}
            onKeyDown={handleKeyDown}
            disabled={asking || loading}
          />
          <button
            className="send-btn"
            onClick={submit}
            disabled={asking || loading || !input.trim()}
            aria-label="发送问题"
          >
            {asking ? <span className="spinner" /> : <SendIcon size={18} />}
          </button>
        </div>
        <div className="composer-meta">
          <span>Enter 发送 · Shift + Enter 换行</span>
          <span>{hasDocs ? `已收录 ${totalChunks} 个片段` : '知识库为空'}</span>
        </div>
      </footer>
    </main>
  );
}
