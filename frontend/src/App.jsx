import { useRef, useState } from 'react';
import { query, uploadDocument } from './api.js';

export default function App() {
  const fileInputRef = useRef(null);
  const [selectedFile, setSelectedFile] = useState(null);
  const [uploading, setUploading] = useState(false);
  const [uploadResult, setUploadResult] = useState(null);
  const [uploadError, setUploadError] = useState('');

  const [question, setQuestion] = useState('');
  const [asking, setAsking] = useState(false);
  const [result, setResult] = useState(null);
  const [queryError, setQueryError] = useState('');

  function handleFileChange(e) {
    setSelectedFile(e.target.files[0] || null);
    setUploadResult(null);
    setUploadError('');
  }

  async function handleUpload() {
    if (!selectedFile) {
      setUploadError('请先选择 .txt 或 .md 文件');
      return;
    }
    setUploading(true);
    setUploadError('');
    setUploadResult(null);
    try {
      const content = await new Promise((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(reader.result);
        reader.onerror = () => reject(new Error('读取文件失败'));
        reader.readAsText(selectedFile);
      });
      const data = await uploadDocument(selectedFile.name, content);
      setUploadResult(data);
    } catch (err) {
      setUploadError(err.message);
    } finally {
      setUploading(false);
    }
  }

  async function handleQuery(e) {
    e.preventDefault();
    if (!question.trim()) {
      setQueryError('请输入问题');
      return;
    }
    setAsking(true);
    setQueryError('');
    setResult(null);
    try {
      const data = await query(question.trim());
      setResult(data);
    } catch (err) {
      setQueryError(err.message);
    } finally {
      setAsking(false);
    }
  }

  return (
    <div className="app">
      <h1>Mini RAG</h1>

      <section className="card">
        <h2>上传文档</h2>
        <div className="row">
          <input
            ref={fileInputRef}
            type="file"
            accept=".txt,.md"
            onChange={handleFileChange}
          />
          <button onClick={handleUpload} disabled={uploading}>
            {uploading ? '上传中...' : '上传'}
          </button>
        </div>
        {uploadResult && (
          <p className="success">
            上传成功：{uploadResult.filename}，共 {uploadResult.chunksCount} 个片段
          </p>
        )}
        {uploadError && <p className="error">{uploadError}</p>}
      </section>

      <section className="card">
        <h2>提问</h2>
        <form className="row" onSubmit={handleQuery}>
          <input
            type="text"
            placeholder="输入你的问题"
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
          />
          <button type="submit" disabled={asking}>
            {asking ? '思考中...' : '提交'}
          </button>
        </form>
        {queryError && <p className="error">{queryError}</p>}
        {result && (
          <div className="result">
            <h3>答案</h3>
            <p>{result.answer}</p>
            <h3>来源</h3>
            {result.sources.length === 0 ? (
              <p className="muted">无匹配来源</p>
            ) : (
              <ul className="sources">
                {result.sources.map((s, i) => (
                  <li key={i}>
                    <div className="source-meta">
                      {s.source} · chunkIndex={s.chunkIndex} · similarity=
                      {Number(s.similarity).toFixed(4)}
                    </div>
                    <div className="source-content">
                      {s.content.length > 200 ? `${s.content.slice(0, 200)}...` : s.content}
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}
      </section>
    </div>
  );
}
