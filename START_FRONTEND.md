# 💻 How to Start the Frontend (Nexus Frontend)

The Nexus Frontend is built with **React 19** and bundled with **Vite**.

---

## 📋 Prerequisites

1. **Node.js (v18.0.0 or higher)**
   - Check if installed:
     ```powershell
     node -v
     npm -v
     ```

---

## ⚡ Quick Start

1. Open PowerShell, Command Prompt, or your IDE terminal.
2. Navigate to the `frontend` directory:
   ```powershell
   cd c:\Users\hsri5\OneDrive\Desktop\Nexus\frontend
   ```
3. Install dependencies (if running for the first time or after pulling changes):
   ```powershell
   npm install
   ```
4. Start the Vite development server:
   ```powershell
   npm run dev
   ```
5. Open your browser and navigate to:
   ```
   http://localhost:5173
   ```

---

## 📜 Available Scripts

Run these commands inside the `frontend` directory:

| Command | Description |
| :--- | :--- |
| `npm run dev` | Starts local development server at `http://localhost:5173` with Hot Module Replacement (HMR). |
| `npm run build` | Compiles and builds production-ready assets into the `dist/` directory. |
| `npm run preview` | Locally previews the production build created by `npm run build`. |
| `npm run lint` | Runs the linter (`oxlint`) to inspect code quality. |

---

## 🛠️ Common Troubleshooting

| Issue | Solution |
| :--- | :--- |
| `Port 5173 is in use` | Vite will automatically suggest or switch to the next open port (e.g. `5174`). You can also specify `--port 3000`. |
| Missing modules / import errors | Run `npm install` inside the `frontend` folder to install dependencies. |
| Cache issues / stale builds | Delete `node_modules` and `.vite` folder, then run `npm install`. |
