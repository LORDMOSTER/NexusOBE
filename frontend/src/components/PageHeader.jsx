import React from 'react';

const PageHeader = ({ title, description, actions }) => (
  <div className="nx-page-header">
    <div>
      <h1 className="nx-page-header-title">{title}</h1>
      <div className="page-title-rule" />
      {description && <p className="nx-page-header-desc">{description}</p>}
    </div>
    {actions && <div className="nx-page-header-actions">{actions}</div>}
  </div>
);

export default PageHeader;
