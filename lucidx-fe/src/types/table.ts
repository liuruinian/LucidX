export interface LxSort {
  field: string;
  direction: 'asc' | 'desc';
}

export interface LxTableQuery {
  pageNum: number;
  pageSize: number;
  orderBy?: string;
  orderDirection?: 'ASC' | 'DESC';
  filters: Record<string, unknown>;
}

export interface LxTablePage<T> {
  records: T[];
  total: number | string;
  pageNum?: number;
  pageSize?: number;
}
