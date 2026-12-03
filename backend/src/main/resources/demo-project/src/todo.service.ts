export interface Todo {
  id: number;
  title: string;
  done: boolean;
}

export class TodoService {
  private items: Todo[] = [];

  add(title: string): Todo {
    const todo = { id: this.items.length + 1, title, done: false };
    this.items.push(todo);
    return todo;
  }

  list(): Todo[] {
    return this.items;
  }
}
