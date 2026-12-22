import { useEffect, useRef, useState } from 'react';
import {
  AlertIcon,
  BackIcon,
  CheckIcon,
  EditIcon,
  FileIcon,
  LogoMark,
  TrashIcon,
  UploadIcon,
} from './Icons.jsx';
import {
  deleteDocument,
  getDocument,
  listDocuments,
  updateDocument,
  uploadDocument,
} from '../api.js';
import { formatTime } from '../utils.js';

function formatSize(bytes) {
  if (bytes < 1024) return `${bytes} B`;
  return `${(bytes / 1024).toFixed(1)} KB`;
}

export default function AdminPage({ onGoChat }) {
  const inputRef = useRef(null);
  const [docs, setDocs] = useState([]);
  const [loading, setLoading] = useState(true);
  const [selectedFile, setSelectedFile] = useState(null);
  const [dragOver, setDragOver] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [error, setError] = useState('');
  const [deletingId, setDeletingId] = useState(null);
  const [editor, setEditor] = useState(null);

  useEffect(() => {
    loadDocs();
  }, []);

  async function loadDocs() {
    setLoading(true);
    try {
      setDocs(await listDocuments());
    } catch (err) {
      setError(err.message || '加载文件列表失败');
    } finally {
      setLoading(false);
    }
  }

  function pickFile(file) {
    if (!file) return;
    if (!/\.(txt|md)$/i.test(file.name)) {
      setError('仅支持 .txt 或 .md 文件');
      return;
    }
    setError('');
    setSelectedFile(file);
  }

  function handleDrop(e) {
    e.preventDefault();
    setDragOver(false);
    pickFile(e.dataTransfer.files[0]);
  }

  async function handleUpload() {
    if (!selectedFile) return;
    setError('');
    const content = await new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result);
      reader.onerror = () => reject(new Error('读取文件失败'));
      reader.readAsText(selectedFile);
    }).catch((err) => {
      setError(err.message);
      return null;
    });
    if (content == null) return;

    setUploading(true);
    try {
      await uploadDocument(selectedFile.name, content);
      setSelectedFile(null);
      await loadDocs();
    } catch (err) {
      setError(err.message || '上传失败');
    } finally {
      setUploading(false);
    }
  }

  async function openEditor(id) {
    setEditor({ id, loading: true, saving: false, filename: '', content: '', error: '' });
    try {
      const detail = await getDocument(id);
      setEditor({
        id,
        loading: false,
        saving: false,
        filename: detail.filename,
        content: detail.content,
        error: '',
      });
    } catch (err) {
      setEditor({
        id,
        loading: false,
        saving: false,
        filename: '',
        content: '',
        error: err.message || '加载文件内容失败',
      });
    }
  }

  function closeEditor() {
    if (editor?.saving) return;
    setEditor(null);
  }

  async function handleSaveEdit() {
    if (!editor || editor.saving) return;
    const filename = editor.filename.trim();
    const content = editor.content;
    if (!filename || !content.trim()) {
      setEditor((prev) => ({ ...prev, error: '文件名和文件内容不能为空' }));
      return;
    }
    setEditor((prev) => ({ ...prev, saving: true, error: '' }));
    try {
      await updateDocument(editor.id, filename, content);
      setEditor(null);
      await loadDocs();
    } catch (err) {
      setEditor((prev) => ({ ...prev, saving: false, error: err.message || '保存失败' }));
    }
  }

  async function handleDelete(doc) {
    if (deletingId) return;
    if (!window.confirm(`删除已向量化文件「${doc.filename}」？对应的向量片段也会一并删除。`)) return;
    setError('');
    setDeletingId(doc.id);
    try {
      await deleteDocument(doc.id);
      await loadDocs();
    } catch (err) {
      setError(err.message || '删除失败');
    } finally {
      setDeletingId(null);
    }
  }

  const totalChunks = docs.reduce((sum, d) => sum + d.chunksCount, 0);

  return (
    <div className="admin-page">
      <header className="admin-header">
        <div className="admin-brand">
          <LogoMark size={42} />
          <div>
            <div className="admin-brand-name">小蓝杯 RAG · 后台管理</div>
            <div className="admin-brand-sub">知识库文件上传与向量化记录</div>
          </div>
        </div>
        <button className="btn-clear" onClick={onGoChat}>
          <BackIcon size={14} />
          <span>返回前台对话</span>
        </button>
      </header>

      <main className="admin-main">
        <section className="admin-card">
          <h2>上传文件</h2>
          <p className="admin-card-desc">
            上传 .txt / .md 文件，系统会切分文本、调用 Embedding 接口向量化并写入 PostgreSQL（pgvector）。
            同名文件重新上传会覆盖原有向量片段。
          </p>

          <div
            className={`admin-dropzone${dragOver ? ' is-over' : ''}${selectedFile ? ' has-file' : ''}`}
            role="button"
            tabIndex={0}
            onClick={() => inputRef.current?.click()}
            onKeyDown={(e) => {
              if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                inputRef.current?.click();
              }
            }}
            onDragOver={(e) => {
              e.preventDefault();
              setDragOver(true);
            }}
            onDragLeave={() => setDragOver(false)}
            onDrop={handleDrop}
          >
            <input
              ref={inputRef}
              type="file"
              accept=".txt,.md"
              className="sr-only"
              onChange={(e) => {
                pickFile(e.target.files[0]);
                e.target.value = '';
              }}
            />
            <span className="admin-dropzone-icon"><UploadIcon size={20} /></span>
            {selectedFile ? (
              <div className="admin-dropzone-file">
                <span className="admin-dropzone-filename">{selectedFile.name}</span>
                <span className="admin-dropzone-size">{formatSize(selectedFile.size)}</span>
              </div>
            ) : (
              <div className="admin-dropzone-hint">
                <strong>拖入或点击选择文件</strong>
                <span>支持 .txt / .md</span>
              </div>
            )}
          </div>

          {selectedFile && (
            <div className="admin-actions">
              <button className="btn-admin-primary" onClick={handleUpload} disabled={uploading}>
                {uploading ? <><span className="spinner" /> 切分与向量化中…</> : '构建知识库'}
              </button>
              <button
                className="btn-admin-ghost"
                onClick={() => {
                  setSelectedFile(null);
                  setError('');
                }}
                disabled={uploading}
                aria-label="移除已选文件"
              >
                <TrashIcon />
              </button>
            </div>
          )}

          {error && (
            <div className="admin-error" role="alert">
              <AlertIcon size={15} />
              <span>{error}</span>
            </div>
          )}
        </section>

        <section className="admin-card">
          <div className="admin-card-head">
            <h2>已向量化文件</h2>
            <span className="admin-count">{docs.length} 份 · {totalChunks} 个片段</span>
          </div>
          {loading ? (
            <div className="admin-loading"><span className="spinner" /> 正在加载文件记录…</div>
          ) : docs.length === 0 ? (
            <p className="admin-empty">还没有向量化文件。上传一份 .txt 或 .md 文件后，记录会显示在这里。</p>
          ) : (
            <div className="doc-table-wrap">
              <table className="doc-table">
                <thead>
                  <tr>
                    <th>文件名</th>
                    <th>片段数</th>
                    <th>向量化时间</th>
                    <th>状态</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  {docs.map((doc) => (
                    <tr key={doc.id}>
                      <td>
                        <span className="doc-table-name">
                          <FileIcon size={15} />
                          <span title={doc.filename}>{doc.filename}</span>
                        </span>
                      </td>
                      <td>{doc.chunksCount}</td>
                      <td>{formatTime(doc.createdAt)}</td>
                      <td>
                        <span className="doc-status">
                          <CheckIcon size={12} />
                          已向量化
                        </span>
                      </td>
                      <td>
                        <div className="doc-row-actions">
                          <button
                            className="doc-action-btn"
                            onClick={() => openEditor(doc.id)}
                            disabled={deletingId === doc.id || uploading}
                          >
                            <EditIcon size={13} />
                            <span>编辑</span>
                          </button>
                          <button
                            className="doc-action-btn is-danger"
                            onClick={() => handleDelete(doc)}
                            disabled={deletingId === doc.id || uploading}
                          >
                            {deletingId === doc.id ? (
                              <span className="spinner" />
                            ) : (
                              <TrashIcon size={13} />
                            )}
                            <span>删除</span>
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      </main>

      {editor && (
        <div
          className="modal-backdrop"
          onMouseDown={(e) => {
            if (e.target === e.currentTarget) closeEditor();
          }}
        >
          <div className="modal" role="dialog" aria-modal="true" aria-label="编辑向量化文件">
            <div className="modal-head">
              <h3>编辑文件</h3>
              <button
                className="modal-close"
                onClick={closeEditor}
                disabled={editor.saving}
                aria-label="关闭"
              >
                ×
              </button>
            </div>
            {editor.loading ? (
              <div className="admin-loading"><span className="spinner" /> 正在加载文件内容…</div>
            ) : (
              <>
                <label className="modal-field">
                  <span>文件名</span>
                  <input
                    type="text"
                    value={editor.filename}
                    onChange={(e) => setEditor((prev) => ({ ...prev, filename: e.target.value }))}
                    disabled={editor.saving}
                    placeholder="例如 demo.md"
                  />
                </label>
                <label className="modal-field">
                  <span>文件内容</span>
                  <textarea
                    rows={12}
                    value={editor.content}
                    onChange={(e) => setEditor((prev) => ({ ...prev, content: e.target.value }))}
                    disabled={editor.saving}
                    placeholder="输入文件内容"
                  />
                </label>
                <p className="modal-hint">保存后会重新切分并向量化该文件，原有向量片段会被覆盖。</p>
                {editor.error && (
                  <div className="admin-error" role="alert">
                    <AlertIcon size={15} />
                    <span>{editor.error}</span>
                  </div>
                )}
                <div className="modal-actions">
                  <button className="btn-admin-cancel" onClick={closeEditor} disabled={editor.saving}>
                    取消
                  </button>
                  <button
                    className="btn-admin-primary"
                    onClick={handleSaveEdit}
                    disabled={editor.saving || !editor.filename.trim() || !editor.content.trim()}
                  >
                    {editor.saving ? <><span className="spinner" /> 重新向量化中…</> : '保存并重新向量化'}
                  </button>
                </div>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
