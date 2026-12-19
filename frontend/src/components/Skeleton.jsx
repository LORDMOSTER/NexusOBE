import React from 'react';

export const SkeletonBlock = ({ width = '100%', height = '16px', radius = '10px', style = {} }) => (
  <div
    className="nx-skeleton"
    aria-hidden="true"
    style={{ width, height, borderRadius: radius, ...style }}
  />
);

export const SkeletonList = ({ rows = 5, rowHeight = '56px' }) => (
  <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }} aria-busy="true" aria-label="Loading">
    {[...Array(rows)].map((_, i) => (
      <SkeletonBlock key={i} height={rowHeight} radius="14px" />
    ))}
  </div>
);

export default SkeletonBlock;
