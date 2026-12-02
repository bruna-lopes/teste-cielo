# React + TypeScript + Vite

This template provides a minimal setup to get React working in Vite with HMR and some ESLint rules.

Currently, two official plugins are available:

- [@vitejs/plugin-react](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react) uses [Oxc](https://oxc.rs)
- [@vitejs/plugin-react-swc](https://github.com/vitejs/vite-plugin-react/blob/main/packages/plugin-react-swc) uses [SWC](https://swc.rs/)

## React Compiler

The React Compiler is not enabled on this template because of its impact on dev & build performances. To add it, see [this documentation](https://react.dev/learn/react-compiler/installation).

## Type checking

Run `npm run typecheck` to check the TypeScript sources. `npm run build` checks types before building the application with Vite.

## Testes unitários

Na pasta `frontend`, rode `npm test` para executar a suíte uma vez ou
`npm run test:watch` para acompanhar alterações. Os testes ficam junto dos
componentes, hooks e serviços. As chamadas HTTP são simuladas, então a suíte
roda sem iniciar o backend ou a Central.

Use Node.js 24.15 ou posterior na linha 24, ou Node.js 26 ou superior.
