import { useEffect, useState } from 'react';
import AdminPage from './components/AdminPage.jsx';
import ChatPage from './components/ChatPage.jsx';

function routeFromHash() {
  return window.location.hash.startsWith('#/admin') ? 'admin' : 'chat';
}

export default function App() {
  const [route, setRoute] = useState(routeFromHash);

  useEffect(() => {
    const onHashChange = () => setRoute(routeFromHash());
    window.addEventListener('hashchange', onHashChange);
    return () => window.removeEventListener('hashchange', onHashChange);
  }, []);

  function go(next) {
    window.location.hash = next === 'admin' ? '#/admin' : '#/chat';
  }

  return route === 'admin' ? (
    <AdminPage onGoChat={() => go('chat')} />
  ) : (
    <ChatPage onGoAdmin={() => go('admin')} />
  );
}
