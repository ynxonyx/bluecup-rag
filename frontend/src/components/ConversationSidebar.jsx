import { ChatIcon, LogoMark, PlusIcon, SettingsIcon, TrashIcon } from './Icons.jsx';
import { formatTime } from '../utils.js';

export default function ConversationSidebar({
  conversations,
  activeId,
  asking,
  onNew,
  onSelect,
  onDelete,
  onGoAdmin,
}) {
  return (
    <aside className="sidebar">
      <div className="brand">
        <LogoMark size={44} />
        <div className="brand-text">
          <div className="brand-name">小蓝杯 RAG</div>
          <div className="brand-sub">BlueCup RAG · 知识助手</div>
        </div>
      </div>

      <button className="btn-new-chat" onClick={onNew} disabled={asking}>
        <PlusIcon size={16} />
        <span>新建对话</span>
      </button>

      <section className="side-section side-conversations">
        <div className="side-title">
          <span>对话记录</span>
          {conversations.length > 0 && <span className="side-count">{conversations.length} 条</span>}
        </div>
        {conversations.length === 0 ? (
          <p className="docs-empty">还没有对话记录。提出第一个问题后，对话会自动保存在这里。</p>
        ) : (
          <ul className="conversation-list">
            {conversations.map((c) => (
              <li key={c.id}>
                <div className={`conversation-item${c.id === activeId ? ' is-active' : ''}`}>
                  <button
                    className="conversation-main"
                    onClick={() => onSelect(c.id)}
                    disabled={asking}
                    title={c.title}
                  >
                    <span className="conversation-icon"><ChatIcon size={14} /></span>
                    <span className="conversation-text">
                      <span className="conversation-title">{c.title}</span>
                      <span className="conversation-time">{formatTime(c.updatedAt)}</span>
                    </span>
                  </button>
                  <button
                    className="conversation-delete"
                    onClick={() => onDelete(c.id)}
                    disabled={asking}
                    aria-label="删除对话"
                    title="删除对话"
                  >
                    <TrashIcon size={14} />
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>

      <footer className="side-footer side-footer-col">
        <button className="side-nav-link" onClick={onGoAdmin}>
          <SettingsIcon size={15} />
          <span>后台管理 · 知识库文件</span>
        </button>
        <span className="side-status">
          <span className="status-dot" />
          <span>后端服务 · localhost:8080</span>
        </span>
      </footer>
    </aside>
  );
}
