import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import 'pretendard/dist/web/variable/pretendardvariable.css'
import './index.css'
import App from './App.tsx'
import Admod from './Admod.tsx'

const isAdmod = window.location.pathname.replace(/\/+$/, '') === '/admod'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    {isAdmod ? <Admod /> : <App />}
  </StrictMode>,
)
