import { Component } from 'react';
import { translate } from '../i18n.js';
import { useStore } from '../store/useStore.js';

/**
 * A render error shows one line and a reload button instead of a blank window. The data is
 * safe: every change is already written or waits in the outbox.
 */
export class ErrorBoundary extends Component {
  constructor(props) {
    super(props);
    this.state = { failed: false };
  }

  static getDerivedStateFromError() {
    return { failed: true };
  }

  componentDidCatch(error) {
    console.error('Planner UI error', error);
  }

  render() {
    if (!this.state.failed) return this.props.children;
    const lang = useStore.getState().settings.lang;
    return (
      <main className="crash" role="alert">
        <p>{translate(lang, 'error.crashed')}</p>
        <button type="button" className="btn primary" onClick={() => window.location.reload()}>
          {translate(lang, 'common.retry')}
        </button>
      </main>
    );
  }
}
