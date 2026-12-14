import { initializeApp, getApps, getApp, type FirebaseApp } from 'firebase/app';
import { getAuth, type Auth } from 'firebase/auth';
import { getDatabase, type Database } from 'firebase/database';

export const firebaseConfig = {
  apiKey: 'AIzaSyA7Y5gWDrhZqEPFC1d0ISzOatwzr4AUKPU',
  authDomain: 'psira-4c983.firebaseapp.com',
  databaseURL: 'https://psira-4c983-default-rtdb.firebaseio.com',
  projectId: 'psira-4c983',
  storageBucket: 'psira-4c983.firebasestorage.app',
  messagingSenderId: '963683107808',
  appId: '1:963683107808:android:347992171c063627a0a185',
};

export const firebaseApp: FirebaseApp =
  getApps().length > 0 ? getApp() : initializeApp(firebaseConfig);

export const auth: Auth = getAuth(firebaseApp);
export const db: Database = getDatabase(firebaseApp);

export const COMMANDER_EMAIL = 'anbuselvan1613@gmail.com';
export const ORACLE_TURN_HOST = '132.226.120.167:3478';
