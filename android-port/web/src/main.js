import { App } from '@capacitor/app';
import { Capacitor } from '@capacitor/core';
import '@fontsource/barlow-condensed/500.css';
import '@fontsource/barlow-condensed/600.css';
import '@fontsource/barlow-condensed/700.css';
import '@fontsource/barlow-condensed/800.css';
import '@fontsource/barlow-condensed/900.css';
import '@fontsource/dm-sans/400.css';
import '@fontsource/dm-sans/500.css';
import '@fontsource/dm-sans/600.css';
import '@fontsource/dm-sans/700.css';
import '@fontsource/dm-sans/800.css';
import './styles.css';
import { bootGame } from './survival-game.js';

if (Capacitor.isNativePlatform()) {
  void App.addListener('backButton', () => {
    if (!window.handleBack?.()) void App.exitApp();
  }).catch((error) => console.warn('Android back-button listener failed', error));
}

bootGame().catch((error) => {
  console.error(error);
  const loading = document.querySelector('#loading-screen');
  if (loading) {
    loading.classList.remove('hidden');
    const message = document.querySelector('#loading-message');
    if (message) message.textContent = 'Could not load the source game data. Please restart the app.';
  }
});
