import { TodoService } from './todo.service';

const todos = new TodoService();
todos.add('Write the first spec');
console.log(todos.list());
