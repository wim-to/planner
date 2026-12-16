import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import './index.css';
import { App } from './App.jsx';
import { ErrorBoundary } from './components/ErrorBoundary.jsx';
import { createPlatform } from './platform/index.js';
import { useStore } from './store/useStore.js';

// Windows 11 with Mica (electron/main.cjs): the window's base layer lets the desktop tint through.
if (new URLSearchParams(window.location.search).get('mica') === '1') document.documentElement.classList.add('mica');

useStore.getState().init(createPlatform());

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <ErrorBoundary>
      <App />
    </ErrorBoundary>
  </StrictMode>,
);
