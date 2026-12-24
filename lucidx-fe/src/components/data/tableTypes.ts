export type LxColumnWidth = 'short' | 'medium' | 'long' | 'wide' | 'flex' | 'auto';

export interface LxColumn<T> {
  id: string;
  header: string;
  key?: keyof T;
  width?: LxColumnWidth | number;
  sortable?: boolean;
  sortField?: string;
  align?: 'left' | 'center' | 'right';
  mono?: boolean;
  value?: (row: T) => unknown;
  slot?: string;
}
