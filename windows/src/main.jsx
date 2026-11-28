import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import './index.css';
import { App } from './App.jsx';
import { createPlatform } from './platform/index.js';
import { useStore } from './store/useStore.js';

useStore.getState().init(createPlatform());

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
